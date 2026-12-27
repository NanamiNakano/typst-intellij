package dev.thynanami.idea.typst.psi.parser

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.ARG
import dev.thynanami.idea.typst.psi.ARRAY_OR_DICT_ITEM
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.DESTRUCTURING_ITEM
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.PARAM
import dev.thynanami.idea.typst.psi.PATTERN_LEAF
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.isTerminator
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

// Cache the role determined after ')' to avoid exponential backtracking in nested closures.
internal fun Parser.exprWithParen(atomic: Boolean) {
    if (atomic) {
        parenthesizedOrArrayOrDict()
        return
    }

    val start = currentOffset
    var m = mark()
    val cached = groupRoles[start]
    val kind = if (cached == null) parenthesizedOrArrayOrDict(allowParams = true) else null
    val role = cached ?: when {
        at(Kind.ARROW) -> Kind.PARAMS
        at(Kind.EQ) && kind != Kind.PARENTHESIZED -> Kind.DESTRUCTURING
        else -> return m.drop()
    }

    val closure = role == Kind.PARAMS
    if (kind != role) {
        if (kind != null) {
            groupRoles[start] = role
            m.rollbackTo()
            m = mark()
        }
        if (closure) params() else destructuringOrParenthesized(true, HashSet())
    }
    if (expect(if (closure) Kind.ARROW else Kind.EQ)) codeExpr()
    m.done(if (closure) Kind.CLOSURE else Kind.DESTRUCT_ASSIGNMENT)
}

// The trailing comma distinguishes (x,) from (x).
private inline fun Parser.parenItems(starters: TokenSet, item: () -> Unit): Boolean {
    var count = 0
    var comma = false
    while (!tokenType.isTerminator()) {
        if (!at(starters)) {
            unexpected()
            continue
        }
        item()
        count++
        if (!tokenType.isTerminator() && expect(Kind.COMMA)) comma = true
    }
    expect(Kind.RIGHT_PAREN)
    return count == 1 && !comma
}

private fun Parser.singleToken(index: Int): Boolean {
    tokenType // Skip whitespace and comments at the end of an expression.
    var i = -1
    while (TRIVIA.contains(rawLookup(i))) i--
    return rawTokenIndex() + i == index
}

private val ESCAPE = Regex("""\\(?:[nrt"\\]|u\{([0-9a-fA-F]*)}?)""")

private fun String.dictionaryKey(): String {
    if (!startsWith('"')) return this
    val key = substring(1, length - 1)
    if ('\\' !in key) return key
    return ESCAPE.replace(key) { match ->
        when (val c = match.value[1]) {
            'n' -> "\n"
            'r' -> "\r"
            't' -> "\t"
            'u' -> {
                val cp = match.groupValues[1].toIntOrNull(16)
                if (cp == null || !Character.isValidCodePoint(cp) || cp in 0xD800..0xDFFF) match.value
                else Character.toString(cp)
            }
            else -> c.toString()
        }
    }
}

private fun Parser.parenthesizedOrArrayOrDict(allowParams: Boolean = false): IElementType {
    val group = mark()
    var positional = false
    var dict = false
    // Reuse simple parameters on '=>'. A binding needs two levels for the pattern and its expression.
    var canBeParams = allowParams && depth + 2 <= MAX_DEPTH
    val seen = HashSet<String>()
    val single = withNlMode(AtNewline.Continue) {
        advanceLexer()
        if (eatIf(Kind.COLON)) {
            dict = true
            canBeParams = false
        }
        parenItems(ARRAY_OR_DICT_ITEM) {
            if (tokenType == Kind.DOTS) {
                spread()
                canBeParams = false
            } else {
                val m = mark()
                val index = rawTokenIndex()
                val first = tokenType
                val key = if (first == Kind.IDENT || first == Kind.STR) tokenText else null
                codeExpr()
                val pair = tokenType == Kind.COLON
                val literal = key != null && (pair || canBeParams) && singleToken(index)
                val unique = literal && seen.add(key.dictionaryKey())
                canBeParams = canBeParams && first == Kind.IDENT && unique
                if (pair) {
                    if (literal && !unique) error("Duplicate key")
                    advanceLexer()
                    codeExpr()
                    m.done(if (literal && first == Kind.IDENT) Kind.NAMED else Kind.KEYED)
                    dict = true
                } else {
                    m.drop()
                    positional = true
                }
            }
        }
    }
    val type = when {
        canBeParams && tokenType == Kind.ARROW -> Kind.PARAMS
        single && positional -> Kind.PARENTHESIZED
        dict -> Kind.DICT
        else -> Kind.ARRAY
    }
    if (dict && positional && type != Kind.PARAMS) error("Cannot mix positional and keyed items")
    group.done(type)
    return type
}

private fun Parser.spread() {
    val m = mark()
    advanceLexer()
    codeExpr()
    m.done(Kind.SPREAD)
}

internal fun Parser.args() {
    if (!directlyAt(Kind.LEFT_PAREN) && !directlyAt(Kind.LEFT_BRACKET)) expected("argument list")
    val m = mark()
    if (at(Kind.LEFT_PAREN)) {
        withNlMode(AtNewline.Continue) {
            advanceLexer()
            val seen = HashSet<String>()
            parenItems(ARG) { arg(seen) }
        }
    }
    while (directlyAt(Kind.LEFT_BRACKET)) contentBlock()
    m.done(Kind.ARGS)
}

private fun Parser.arg(seen: MutableSet<String>) {
    if (at(Kind.DOTS)) return spread()
    val m = mark()
    val index = rawTokenIndex()
    val name = if (at(Kind.IDENT)) tokenText else null
    codeExpr()
    if (at(Kind.COLON)) {
        if (name == null || !singleToken(index)) expected("identifier")
        else if (!seen.add(name)) error("Duplicate argument")
        advanceLexer()
        codeExpr()
        m.done(Kind.NAMED)
    } else {
        m.drop()
    }
}

internal fun Parser.params() {
    val m = mark()
    withNlMode(AtNewline.Continue) {
        advanceLexer()
        val seen = HashSet<String>()
        var sink = false
        parenItems(PARAM) {
            val param = mark()
            if (eatIf(Kind.DOTS)) {
                if (at(PATTERN_LEAF)) patternLeaf(false, seen)
                if (sink) error("Only one argument sink is allowed")
                sink = true
                param.done(Kind.SPREAD)
            } else {
                val index = rawTokenIndex()
                val ident = at(Kind.IDENT)
                pattern(false, seen)
                if (at(Kind.COLON)) {
                    if (!ident || !singleToken(index)) expected("identifier")
                    advanceLexer()
                    codeExpr()
                    param.done(Kind.NAMED)
                } else {
                    param.drop()
                }
            }
        }
    }
    m.done(Kind.PARAMS)
}

internal fun Parser.pattern(reassignment: Boolean = false, seen: MutableSet<String> = HashSet()) {
    nested {
        when (tokenType) {
            Kind.UNDERSCORE -> advanceLexer()
            Kind.LEFT_PAREN -> destructuringOrParenthesized(reassignment, seen)
            else -> patternLeaf(reassignment, seen)
        }
    }
}

private fun Parser.patternLeaf(reassignment: Boolean, seen: MutableSet<String>) {
    if (at(KEYWORD)) return unexpected("Expected pattern")
    if (!at(PATTERN_LEAF)) return expected("pattern")
    val index = rawTokenIndex()
    val name = if (tokenType == Kind.IDENT) tokenText else null
    codeExprPrec(atomic = true, minPrec = 0)
    if (!reassignment) {
        if (name == null || !singleToken(index)) error("Expected pattern")
        else if (!seen.add(name)) error("Duplicate binding")
    }
}

private fun Parser.destructuringOrParenthesized(reassignment: Boolean, seen: MutableSet<String>) {
    val group = mark()
    var sink = false
    var positional = false
    val single = withNlMode(AtNewline.Continue) {
        advanceLexer()
        parenItems(DESTRUCTURING_ITEM) {
            val m = mark()
            if (eatIf(Kind.DOTS)) {
                if (at(PATTERN_LEAF)) patternLeaf(reassignment, seen)
                if (sink) error("Only one destructuring sink is allowed")
                sink = true
                m.done(Kind.SPREAD)
            } else {
                val named = at(Kind.IDENT) && lookAhead(1) == Kind.COLON
                if (named) advanceLexer() else pattern(reassignment, seen)
                if (eatIf(Kind.COLON)) {
                    if (!named) error("Expected identifier")
                    pattern(reassignment, seen)
                    m.done(Kind.NAMED)
                } else {
                    m.drop()
                    positional = true
                }
            }
        }
    }
    group.done(if (single && positional) Kind.PARENTHESIZED else Kind.DESTRUCTURING)
}

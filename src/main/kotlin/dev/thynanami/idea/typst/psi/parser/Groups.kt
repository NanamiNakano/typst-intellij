package dev.thynanami.idea.typst.psi.parser

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.ARGUMENT
import dev.thynanami.idea.typst.psi.ARRAY_OR_DICTIONARY_ITEM
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.DESTRUCTURING_ITEM
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.PARAMETER
import dev.thynanami.idea.typst.psi.PATTERN_LEAF
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.isTerminator
import dev.thynanami.idea.typst.psi.tree.decodeStringLiteral
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

// Cache the role determined after ')' to avoid exponential backtracking in nested closures.
internal fun Parser.expressionWithParentheses(atomic: Boolean) {
    if (atomic) {
        parenthesizedOrArrayOrDictionary()
        return
    }

    val start = currentOffset
    var expression = mark()
    val cached = groupRoles[start]
    val kind = if (cached == null) parenthesizedOrArrayOrDictionary(allowParameters = true) else null
    val role = cached ?: when {
        at(Kind.ARROW) -> Kind.PARAMS
        at(Kind.EQ) && kind != Kind.PARENTHESIZED -> Kind.DESTRUCTURING
        else -> return expression.drop()
    }

    val closure = role == Kind.PARAMS
    if (kind != role) {
        if (kind != null) {
            groupRoles[start] = role
            expression.rollbackTo()
            expression = mark()
        }
        if (closure) parameters() else destructuringOrParenthesized(true, HashSet())
    }
    if (expect(if (closure) Kind.ARROW else Kind.EQ)) codeExpression()
    expression.done(if (closure) Kind.CLOSURE else Kind.DESTRUCT_ASSIGNMENT)
}

// The trailing comma distinguishes (x,) from (x).
private inline fun Parser.parenthesizedItems(starters: TokenSet, item: () -> Unit): Boolean {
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

private fun Parser.parenthesizedOrArrayOrDictionary(allowParameters: Boolean = false): IElementType {
    val group = mark()
    var positional = false
    var isDictionary = false
    // Reuse simple parameters on '=>'. A binding needs two levels for the pattern and its expression.
    var canBeParameters = allowParameters && depth + 2 <= MAX_DEPTH
    val seen = HashSet<String>()
    val single = withNewlineMode(AtNewline.Continue) {
        advanceLexer()
        if (eatIf(Kind.COLON)) {
            isDictionary = true
            canBeParameters = false
        }
        parenthesizedItems(ARRAY_OR_DICTIONARY_ITEM) {
            if (tokenType == Kind.DOTS) {
                spread()
                canBeParameters = false
            } else {
                val item = mark()
                val index = rawTokenIndex()
                val first = tokenType
                val key = if (first == Kind.IDENT || first == Kind.STR) tokenText else null
                codeExpression()
                val pair = tokenType == Kind.COLON
                val literal = key != null && (pair || canBeParameters) && singleToken(index)
                val unique = literal && seen.add(if (first == Kind.STR) key.decodeStringLiteral() else key)
                canBeParameters = canBeParameters && first == Kind.IDENT && unique
                if (pair) {
                    if (literal && !unique) error("Duplicate key")
                    advanceLexer()
                    codeExpression()
                    item.done(if (literal && first == Kind.IDENT) Kind.NAMED else Kind.KEYED)
                    isDictionary = true
                } else {
                    item.drop()
                    positional = true
                }
            }
        }
    }
    val type = when {
        canBeParameters && tokenType == Kind.ARROW -> Kind.PARAMS
        single && positional -> Kind.PARENTHESIZED
        isDictionary -> Kind.DICT
        else -> Kind.ARRAY
    }
    if (isDictionary && positional && type != Kind.PARAMS) error("Cannot mix positional and keyed items")
    group.done(type)
    return type
}

private fun Parser.spread() {
    val spread = mark()
    advanceLexer()
    codeExpression()
    spread.done(Kind.SPREAD)
}

internal fun Parser.arguments() {
    if (!directlyAt(Kind.LEFT_PAREN) && !directlyAt(Kind.LEFT_BRACKET)) expected("argument list")
    val arguments = mark()
    if (at(Kind.LEFT_PAREN)) {
        withNewlineMode(AtNewline.Continue) {
            advanceLexer()
            val seen = HashSet<String>()
            parenthesizedItems(ARGUMENT) { argument(seen) }
        }
    }
    while (directlyAt(Kind.LEFT_BRACKET)) contentBlock()
    arguments.done(Kind.ARGS)
}

private fun Parser.argument(seen: MutableSet<String>) {
    if (at(Kind.DOTS)) return spread()
    val argument = mark()
    val index = rawTokenIndex()
    val name = if (at(Kind.IDENT)) tokenText else null
    codeExpression()
    if (at(Kind.COLON)) {
        if (name == null || !singleToken(index)) expected("identifier")
        else if (!seen.add(name)) error("Duplicate argument")
        advanceLexer()
        codeExpression()
        argument.done(Kind.NAMED)
    } else {
        argument.drop()
    }
}

internal fun Parser.parameters() {
    val parameters = mark()
    withNewlineMode(AtNewline.Continue) {
        advanceLexer()
        val seen = HashSet<String>()
        var sink = false
        parenthesizedItems(PARAMETER) {
            val parameter = mark()
            if (eatIf(Kind.DOTS)) {
                if (at(PATTERN_LEAF)) patternLeaf(false, seen)
                if (sink) error("Only one argument sink is allowed")
                sink = true
                parameter.done(Kind.SPREAD)
            } else {
                val index = rawTokenIndex()
                val startsWithIdentifier = at(Kind.IDENT)
                pattern(false, seen)
                if (at(Kind.COLON)) {
                    if (!startsWithIdentifier || !singleToken(index)) expected("identifier")
                    advanceLexer()
                    codeExpression()
                    parameter.done(Kind.NAMED)
                } else {
                    parameter.drop()
                }
            }
        }
    }
    parameters.done(Kind.PARAMS)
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
    codeExpression(atomic = true)
    if (!reassignment) {
        if (name == null || !singleToken(index)) error("Expected pattern")
        else if (!seen.add(name)) error("Duplicate binding")
    }
}

private fun Parser.destructuringOrParenthesized(reassignment: Boolean, seen: MutableSet<String>) {
    val group = mark()
    var sink = false
    var positional = false
    val single = withNewlineMode(AtNewline.Continue) {
        advanceLexer()
        parenthesizedItems(DESTRUCTURING_ITEM) {
            val item = mark()
            if (eatIf(Kind.DOTS)) {
                if (at(PATTERN_LEAF)) patternLeaf(reassignment, seen)
                if (sink) error("Only one destructuring sink is allowed")
                sink = true
                item.done(Kind.SPREAD)
            } else {
                val named = at(Kind.IDENT) && lookAhead(1) == Kind.COLON
                if (named) advanceLexer() else pattern(reassignment, seen)
                if (eatIf(Kind.COLON)) {
                    if (!named) error("Expected identifier")
                    pattern(reassignment, seen)
                    item.done(Kind.NAMED)
                } else {
                    item.drop()
                    positional = true
                }
            }
        }
    }
    group.done(if (single && positional) Kind.PARENTHESIZED else Kind.DESTRUCTURING)
}

package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.PsiBuilder
import com.intellij.lang.WhitespacesBinders
import com.intellij.psi.TokenType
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
    if (!expect(if (closure) Kind.ARROW else Kind.EQ)) return expression.drop()
    codeExpression()
    expression.done(if (closure) Kind.CLOSURE else Kind.DESTRUCT_ASSIGNMENT)
}

// The trailing comma distinguishes (x,) from (x).
private inline fun Parser.parenthesizedItems(
    starters: TokenSet,
    beforeItems: () -> Unit = {},
    item: () -> Unit,
): Boolean = withNewlineMode(AtNewline.Continue) {
    val open = openDelimiter()
    beforeItems()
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
    closeDelimiter(open, Kind.RIGHT_PAREN)
    count == 1 && !comma
}

// A bare literal has no completed marker. For a compound expression use the
// outermost node, e.g. the whole call in a rejected pattern f(x).
private fun Parser.parsedKind(marker: PsiBuilder.Marker): IElementType {
    val node = latestDoneMarker as? PsiBuilder.Marker
    if (node != null && node.startIndex == marker.startIndex && node.endIndex > node.startIndex) return node.tokenType
    return rawLookup(marker.startIndex - rawTokenIndex())!!
}

private fun Parser.leafText(marker: PsiBuilder.Marker): String {
    val offset = marker.startIndex - rawTokenIndex()
    return originalText.subSequence(rawTokenTypeStart(offset), rawTokenTypeStart(offset + 1)).toString()
}

private fun Parser.checkUnique(marker: PsiBuilder.Marker, seen: MutableSet<String>, what: String) {
    val name = leafText(marker)
    if (seen.add(name)) marker.drop() else marker.report("duplicate $what: $name")
}

// Typst replaces a rejected node with one error, discarding nested diagnostics.
private fun Parser.replaceWithError(marker: PsiBuilder.Marker, message: String) {
    val end = rawTokenIndex()
    marker.rollbackTo()
    val error = mark()
    rawAdvanceLexer(end - rawTokenIndex())
    error.report(message)
    if (triviaFlushed) error.setCustomEdgeTokenBinders(null, WhitespacesBinders.GREEDY_RIGHT_BINDER)
}

private fun Parser.reject(marker: PsiBuilder.Marker, expected: String, actual: IElementType) {
    if (actual == TokenType.ERROR_ELEMENT) return marker.drop()
    val message = "expected $expected, found ${actual.description()}"
    if (expected == "identifier" && KEYWORD.contains(actual)) {
        marker.report(message, keywordHint(leafText(marker)))
    } else {
        replaceWithError(marker, message)
    }
}

private fun Parser.parenthesizedOrArrayOrDictionary(allowParameters: Boolean = false): IElementType {
    val group = mark()
    var positional = false
    var kind: IElementType? = null
    // Reuse simple parameters on '=>'. A binding needs two levels for the pattern and its expression.
    var canBeParameters = allowParameters && depth + 2 <= MAX_DEPTH
    val seen = HashSet<String>()
    val single = parenthesizedItems(ARRAY_OR_DICTIONARY_ITEM, beforeItems = {
        if (eatIf(Kind.COLON)) {
            kind = Kind.DICT
            canBeParameters = false
        }
    }) {
        if (at(Kind.DOTS)) {
            spread()
            canBeParameters = false
            return@parenthesizedItems
        }

        val item = mark()
        codeExpression()
        val actual = parsedKind(item)
        val pair = at(Kind.COLON)
        val itemKind = if (pair) Kind.DICT else Kind.ARRAY
        if (kind == null) kind = itemKind
        canBeParameters = canBeParameters && actual == Kind.IDENT && kind == itemKind

        if (pair) {
            val pairKind = if (actual == Kind.IDENT) Kind.NAMED else Kind.KEYED
            val entry = item.precede()
            val key = when (actual) {
                Kind.IDENT -> leafText(item)
                Kind.STR -> leafText(item).decodeStringLiteral()
                else -> null
            }
            if (key != null && !seen.add(key)) {
                canBeParameters = false
                item.report("duplicate key: $key")
            } else item.drop()
            advanceLexer()
            codeExpression()
            if (kind == Kind.ARRAY) reject(entry, "expression", pairKind) else entry.done(pairKind)
        } else {
            positional = true
            if (canBeParameters && !seen.add(leafText(item))) canBeParameters = false
            if (kind == Kind.DICT) reject(item, "named or keyed pair", actual) else item.drop()
        }
    }
    val type = when {
        canBeParameters && at(Kind.ARROW) -> Kind.PARAMS
        single && positional -> Kind.PARENTHESIZED
        else -> kind ?: Kind.ARRAY
    }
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
    if (!directlyAt(Kind.LEFT_PAREN) && !directlyAt(Kind.LEFT_BRACKET)) {
        expected("argument list")
        if (at(Kind.LEFT_PAREN) || at(Kind.LEFT_BRACKET)) hint("there may not be any spaces before the argument list")
    }
    val arguments = mark()
    if (at(Kind.LEFT_PAREN)) {
        val seen = HashSet<String>()
        parenthesizedItems(ARGUMENT) {
            if (at(Kind.DOTS)) spread()
            else namedItem(seen, { codeExpression() }) { codeExpression() }
        }
    }
    while (directlyAt(Kind.LEFT_BRACKET)) contentBlock()
    arguments.done(Kind.ARGS)
}

// Arguments, parameters and destructuring keys all recover at the colon.
private inline fun Parser.namedItem(
    arguments: MutableSet<String>? = null,
    head: () -> Unit,
    value: () -> Unit,
): Boolean {
    val name = mark()
    head()
    if (!at(Kind.COLON)) {
        name.drop()
        return false
    }

    val item = name.precede()
    val actual = parsedKind(name)
    when {
        actual != Kind.IDENT -> reject(name, "identifier", actual)
        arguments != null -> checkUnique(name, arguments, "argument")
        else -> name.drop()
    }
    advanceLexer()
    value()
    item.done(Kind.NAMED)
    return true
}

internal fun Parser.parameters() {
    val parameters = mark()
    val seen = HashSet<String>()
    var sink = false
    parenthesizedItems(PARAMETER) {
        if (at(Kind.DOTS)) {
            val item = mark()
            advanceLexer()
            if (at(PATTERN_LEAF)) patternLeaf(false, seen, "parameter")
            if (sink) replaceWithError(item, "only one argument sink is allowed") else item.done(Kind.SPREAD)
            sink = true
        } else {
            namedItem(head = { pattern(false, seen, "parameter") }) { codeExpression() }
        }
    }
    parameters.done(Kind.PARAMS)
}

internal fun Parser.pattern(
    reassignment: Boolean = false,
    seen: MutableSet<String> = HashSet(),
    binding: String = "binding",
) {
    nested {
        when (tokenType) {
            Kind.UNDERSCORE -> advanceLexer()
            Kind.LEFT_PAREN -> destructuringOrParenthesized(reassignment, seen)
            else -> patternLeaf(reassignment, seen, binding)
        }
    }
}

private fun Parser.patternLeaf(reassignment: Boolean, seen: MutableSet<String>, binding: String) {
    if (at(KEYWORD)) return expectedKeyword("pattern")
    if (!at(PATTERN_LEAF)) return expected("pattern")
    val leaf = mark()
    codeExpression(atomic = true)
    val actual = parsedKind(leaf)
    when {
        reassignment -> leaf.drop()
        actual != Kind.IDENT -> reject(leaf, "pattern", actual)
        else -> checkUnique(leaf, seen, binding)
    }
}

private fun Parser.destructuringOrParenthesized(reassignment: Boolean, seen: MutableSet<String>) {
    val group = mark()
    var sink = false
    var positional = false
    val single = parenthesizedItems(DESTRUCTURING_ITEM) {
        if (at(Kind.DOTS)) {
            val item = mark()
            advanceLexer()
            if (at(PATTERN_LEAF)) patternLeaf(reassignment, seen, "binding")
            if (sink) replaceWithError(item, "only one destructuring sink is allowed") else item.done(Kind.SPREAD)
            sink = true
        } else {
            val named = namedItem(head = {
                if (at(Kind.IDENT) && lookAhead(1) == Kind.COLON) advanceLexer() else pattern(reassignment, seen)
            }) { pattern(reassignment, seen) }
            if (!named) positional = true
        }
    }
    group.done(if (single && positional) Kind.PARENTHESIZED else Kind.DESTRUCTURING)
}

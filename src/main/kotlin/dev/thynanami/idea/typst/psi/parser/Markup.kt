package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.WhitespacesBinders
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.DeclarationType
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal fun Parser.markup(
    atStart: Boolean,
    stop: IElementType? = null,
    wrapTrivia: Boolean = false,
    topLevel: Boolean = false,
) {
    val start = currentOffset
    val markup = mark()
    markupExpressions(atStart, stop, topLevel)
    if (wrapTrivia) flushTrivia()
    markup.done(Kind.MARKUP)
    // Empty list items and headings retain the space after their marker.
    if (wrapTrivia || start == currentOffset) {
        val right = if (wrapTrivia) WhitespacesBinders.GREEDY_RIGHT_BINDER else null
        markup.setCustomEdgeTokenBinders(WhitespacesBinders.GREEDY_LEFT_BINDER, right)
    }
}

private fun Parser.markupExpressions(atStart: Boolean, stop: IElementType?, topLevel: Boolean) {
    if (depth >= MAX_DEPTH) {
        val end = if (stop == null) TokenSet.create(Kind.RIGHT_BRACKET) else TokenSet.create(Kind.RIGHT_BRACKET, stop)
        return depthError(end)
    }
    var lineStart = atStart || hadNewline()
    var nesting = 0
    while (!eof() && tokenType != stop) {
        if (!topLevel && at(Kind.RIGHT_BRACKET) && nesting == 0) break
        nested {
            when (val kind = tokenType) {
                Kind.LEFT_BRACKET -> {
                    nesting++
                    convertAndEat(Kind.TEXT)
                }
                Kind.RIGHT_BRACKET -> if (nesting == 0) unexpected("try using a backslash escape: \\]") else {
                    nesting--
                    convertAndEat(Kind.TEXT)
                }
                Kind.TEXT, Kind.LINEBREAK, Kind.ESCAPE, Kind.SHORTHAND, Kind.SMART_QUOTE, Kind.LINK -> advanceLexer()
                Kind.LABEL -> convertAndEat(DeclarationType.LABEL)
                Kind.RAW_DELIM -> raw()
                Kind.HASH -> embeddedCodeExpression(inMarkup = true)
                Kind.DOLLAR -> equation()
                Kind.STAR -> emphasis(Kind.STAR, Kind.STRONG)
                Kind.UNDERSCORE -> emphasis(Kind.UNDERSCORE, Kind.EMPH)
                Kind.REF_MARKER -> reference()
                Kind.HEADING_MARKER -> if (lineStart) heading() else convertAndEat(Kind.TEXT)
                Kind.LIST_MARKER, Kind.ENUM_MARKER, Kind.TERM_MARKER ->
                    if (lineStart) listItem(kind) else convertAndEat(Kind.TEXT)
                Kind.COLON -> convertAndEat(Kind.TEXT)
                else -> unexpected()
            }
        }
        lineStart = hadNewline()
    }
}

private fun Parser.emphasis(delimiter: IElementType, kind: IElementType) {
    val emphasis = mark()
    val open = openDelimiter()
    withNewlineMode(AtNewline.StopAtParagraphBreak) {
        markup(atStart = false, stop = delimiter, wrapTrivia = true)
        closeDelimiter(open, delimiter)
    }
    emphasis.done(kind)
}

private fun Parser.heading() {
    val heading = mark()
    advanceLexer()
    withNewlineMode(AtNewline.Stop) { markup(atStart = false, stop = Kind.LABEL) }
    heading.done(Kind.HEADING)
}

private fun Parser.listItem(marker: IElementType) {
    val item = mark()
    withNewlineMode(AtNewline.RequireColumn) {
        advanceLexer()
        if (marker == Kind.TERM_MARKER) {
            withNewlineMode(AtNewline.Stop) { markup(atStart = false, stop = Kind.COLON) }
            expect(Kind.COLON)
        }
        markup(atStart = true)
    }
    val kind = when (marker) {
        Kind.LIST_MARKER -> Kind.LIST_ITEM
        Kind.ENUM_MARKER -> Kind.ENUM_ITEM
        else -> Kind.TERM_ITEM
    }
    item.done(kind)
}

private fun Parser.reference() {
    val reference = mark()
    advanceLexer()
    if (directlyAt(Kind.LEFT_BRACKET)) contentBlock()
    reference.done(Kind.REF)
}

internal fun Parser.contentBlock() {
    val block = mark()
    val open = openDelimiter()
    withNewlineMode(AtNewline.Continue) {
        markup(atStart = true, wrapTrivia = true)
        closeDelimiter(open, Kind.RIGHT_BRACKET)
    }
    block.done(Kind.CONTENT_BLOCK)
}

internal fun Parser.raw() {
    val raw = mark()
    rawTokens()
    raw.done(Kind.RAW)
}

// A rejected raw block is one error, without a nested PsiRaw or its warnings.
internal fun Parser.rawTokens() {
    advanceLexer()
    eatIf(Kind.RAW_LANG)
    while (at(Kind.RAW_TRIMMED) || at(Kind.TEXT)) advanceLexer()
    expect(Kind.RAW_DELIM)
}

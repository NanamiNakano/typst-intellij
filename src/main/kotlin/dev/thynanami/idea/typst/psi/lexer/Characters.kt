package dev.thynanami.idea.typst.psi.lexer

import dev.thynanami.idea.typst.psi.isRustAlphanumeric
import dev.thynanami.idea.typst.psi.isRustNumeric
import dev.thynanami.idea.typst.psi.isRustWhitespace
import java.lang.Character.UnicodeScript

// Differences between JBR 25's ID and unicode-ident 1.0.16's XID properties.
private fun excludedFromXid(codePoint: Int) = when (codePoint) {
    0x037A, 0x2E2F, 0x309B, 0x309C, in 0xFC5E..0xFC63, 0xFDFA, 0xFDFB,
    0xFE70, 0xFE72, 0xFE74, 0xFE76, 0xFE78, 0xFE7A, 0xFE7C, 0xFE7E -> true
    else -> false
}

private fun isXidStart(codePoint: Int) = when (codePoint) {
    0x0E33, 0x0EB3, 0xFF9E, 0xFF9F -> false
    else -> Character.isUnicodeIdentifierStart(codePoint) && !excludedFromXid(codePoint)
}

private fun isXidContinue(codePoint: Int) =
    codePoint == 0x200C || codePoint == 0x200D ||
        Character.isUnicodeIdentifierPart(codePoint) &&
        !Character.isIdentifierIgnorable(codePoint) &&
        !excludedFromXid(codePoint)

internal fun isIdentifierStart(codePoint: Int) = codePoint == '_'.code || isXidStart(codePoint)
internal fun isIdentifierContinue(codePoint: Int) = codePoint == '-'.code || isXidContinue(codePoint)
internal fun isMathIdentifierStart(codePoint: Int) = isXidStart(codePoint)
internal fun isMathIdentifierContinue(codePoint: Int) = codePoint != '_'.code && isXidContinue(codePoint)
internal fun isValidInLabelLiteral(codePoint: Int) =
    isIdentifierContinue(codePoint) || codePoint == ':'.code || codePoint == '.'.code

private inline fun CharSequence.span(start: Int, end: Int, accept: (Int) -> Boolean): Int {
    var i = start
    while (i < end) {
        val codePoint = Character.codePointAt(this, i)
        if (!accept(codePoint)) break
        i += Character.charCount(codePoint)
    }
    return i
}

internal fun CharSequence.identifierEnd(start: Int, end: Int) = span(start, end, ::isIdentifierContinue)
internal fun CharSequence.mathIdentifierEnd(start: Int, end: Int) = span(start, end, ::isMathIdentifierContinue)
internal fun CharSequence.labelEnd(start: Int, end: Int) = span(start, end, ::isValidInLabelLiteral)
internal fun CharSequence.mathNumberEnd(start: Int, end: Int): Int {
    val dot = span(start, end, ::isRustNumeric)
    if (dot + 1 >= end || this[dot] != '.' || !isRustNumeric(Character.codePointAt(this, dot + 1))) return dot
    return span(dot + 1, end, ::isRustNumeric)
}

internal fun CharSequence.spaceOrEnd(position: Int, end: Int) =
    position == end || isRustWhitespace(this[position].code) || startsWith("//", position) || startsWith("/*", position)

internal fun isWordy(codePoint: Int) = isRustAlphanumeric(codePoint) && when (UnicodeScript.of(codePoint)) {
    UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL -> false
    else -> true
}

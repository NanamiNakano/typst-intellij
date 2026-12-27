package dev.thynanami.idea.typst.psi.lexer

import dev.thynanami.idea.typst.psi.isRustAlphanumeric
import dev.thynanami.idea.typst.psi.isRustNumeric
import dev.thynanami.idea.typst.psi.isRustWhitespace
import java.lang.Character.UnicodeScript

// Differences between JBR 25's ID and unicode-ident 1.0.16's XID properties.
private fun excludedFromXid(c: Int) = when (c) {
    0x037A, 0x2E2F, 0x309B, 0x309C, in 0xFC5E..0xFC63, 0xFDFA, 0xFDFB,
    0xFE70, 0xFE72, 0xFE74, 0xFE76, 0xFE78, 0xFE7A, 0xFE7C, 0xFE7E -> true
    else -> false
}

private fun isXidStart(c: Int) = when (c) {
    0x0E33, 0x0EB3, 0xFF9E, 0xFF9F -> false
    else -> Character.isUnicodeIdentifierStart(c) && !excludedFromXid(c)
}

private fun isXidContinue(c: Int) =
    c == 0x200C || c == 0x200D ||
        Character.isUnicodeIdentifierPart(c) && !Character.isIdentifierIgnorable(c) && !excludedFromXid(c)

internal fun isIdStart(cp: Int) = cp == '_'.code || isXidStart(cp)
internal fun isIdContinue(cp: Int) = cp == '-'.code || isXidContinue(cp)
internal fun isMathIdStart(cp: Int) = isXidStart(cp)
internal fun isMathIdContinue(cp: Int) = cp != '_'.code && isXidContinue(cp)
internal fun isValidInLabelLiteral(cp: Int) = isIdContinue(cp) || cp == ':'.code || cp == '.'.code

private inline fun CharSequence.span(start: Int, end: Int, accept: (Int) -> Boolean): Int {
    var i = start
    while (i < end) {
        val cp = Character.codePointAt(this, i)
        if (!accept(cp)) break
        i += Character.charCount(cp)
    }
    return i
}

internal fun CharSequence.identEnd(start: Int, end: Int) = span(start, end, ::isIdContinue)
internal fun CharSequence.mathIdentEnd(start: Int, end: Int) = span(start, end, ::isMathIdContinue)
internal fun CharSequence.labelEnd(start: Int, end: Int) = span(start, end, ::isValidInLabelLiteral)
internal fun CharSequence.mathNumberEnd(start: Int, end: Int): Int {
    val dot = span(start, end, ::isRustNumeric)
    if (dot + 1 >= end || this[dot] != '.' || !isRustNumeric(Character.codePointAt(this, dot + 1))) return dot
    return span(dot + 1, end, ::isRustNumeric)
}

internal fun CharSequence.spaceOrEnd(pos: Int, end: Int) =
    pos == end || isRustWhitespace(this[pos].code) || startsWith("//", pos) || startsWith("/*", pos)

internal fun isWordy(cp: Int) = isRustAlphanumeric(cp) && when (UnicodeScript.of(cp)) {
    UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL -> false
    else -> true
}

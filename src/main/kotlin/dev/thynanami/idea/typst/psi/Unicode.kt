package dev.thynanami.idea.typst.psi

// Additional MathClass::Alphabetic characters not already alphabetic in Unicode.
internal fun isMathAlphabetic(cp: Int) = when (cp) {
    0x608, 0x2118, 0x1D6C1, 0x1D6DB, 0x1D6FB, 0x1D715, 0x1D735, 0x1D74F,
    0x1D76F, 0x1D789, 0x1D7A9, 0x1D7C3 -> true
    else -> false
}

internal fun isRustWhitespace(cp: Int) = cp in 9..13 || cp == 0x85 || Character.isSpaceChar(cp)
internal fun isNewline(cp: Int) = cp in 10..13 || cp == 0x85 || cp == 0x2028 || cp == 0x2029

internal fun CharSequence.hasNewlines(start: Int, end: Int, required: Int = 1): Boolean {
    var count = 0
    for (i in start until end) {
        if (this[i] == '\n' && i > start && this[i - 1] == '\r') continue
        if (isNewline(this[i].code) && ++count == required) return true
    }
    return false
}

// Compare columns only at a line break. Inline list items can share a very long line.
internal fun CharSequence.isIndented(offset: Int, marker: Int) = column(offset) > column(marker)

// Typst counts Unicode scalars, including one column per tab.
private fun CharSequence.column(offset: Int): Int {
    var i = offset
    var count = 0
    while (i > 0) {
        val c = Character.codePointBefore(this, i)
        if (isNewline(c)) break
        i -= Character.charCount(c)
        count++
    }
    return count
}

// Unicode 18 additions in Rust 1.101 missing from JBR 25.
internal fun isRustNumeric(cp: Int) = when (cp) {
    in 0x11DE0..0x11DE9, 0x1246F, in 0x12475..0x1247F, in 0x12550..0x12686, in 0x16FF4..0x16FF6 -> true
    else -> Character.getType(cp) in Character.DECIMAL_DIGIT_NUMBER.toInt()..Character.OTHER_NUMBER.toInt()
}

internal fun isRustAlphabetic(cp: Int) = Character.isAlphabetic(cp) || when (cp) {
    0x558, in 0x58B..0x58C, in 0x5C8..0x5C9, 0x88F, 0xC5C, 0xCDC, 0x208F, in 0x209D..0x209F,
    in 0xA7CE..0xA7CF, 0xA7D2, 0xA7D4, 0xA7DD, 0xA7E2, 0xA7F1, in 0xAB6C..0xAB6D,
    in 0x107BB..0x107BF, in 0x10940..0x10959, in 0x10EC5..0x10EC7, in 0x10ECB..0x10ECD,
    in 0x10ED9..0x10EEE, 0x10EF3, 0x10EF5, in 0x10EF7..0x10EF8, in 0x10EFA..0x10EFB,
    0x11B0A, in 0x11B60..0x11B67, in 0x11DB0..0x11DDB, in 0x11DF0..0x11DF1,
    0x1246F, in 0x12475..0x1247F, in 0x12550..0x12686, in 0x16EA0..0x16EB8, in 0x16EBB..0x16ED3,
    in 0x16FF2..0x16FF6, in 0x187F8..0x187FF, in 0x18CD6..0x18CDA, in 0x18D09..0x18D20,
    in 0x18D80..0x18DF2, in 0x18E00..0x19191, in 0x191A0..0x191D2, in 0x1B123..0x1B128,
    0x1B168, 0x1D6A6, in 0x1DF1F..0x1DF24, in 0x1DF2B..0x1DF81, in 0x1DF90..0x1DF96,
    in 0x1DFCD..0x1DFFF, in 0x1E6C0..0x1E6DE, in 0x1E6E0..0x1E6F5, in 0x1E6FE..0x1E6FF,
    in 0x2B73A..0x2B73F, 0x2B81E, in 0x2CEA2..0x2CEAD, in 0x323B0..0x33479, in 0x3D000..0x3FC3F -> true
    else -> false
}

internal fun isRustAlphanumeric(cp: Int) = isRustAlphabetic(cp) || isRustNumeric(cp)

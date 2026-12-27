package dev.thynanami.idea.typst.psi.lexer

import java.util.regex.Pattern

private val GRAPHEME = Pattern.compile("\\X")

// Only Extend may intervene between a pictograph and its ZWJ (UAX #29 GB11).
private fun isExtend(cp: Int) = when (cp) {
    0x200C, 0xFF9E, 0xFF9F, in 0x1F3FB..0x1F3FF, in 0xE0020..0xE007F,
    0x9BE, 0x9D7, 0xB3E, 0xB57, 0xBBE, 0xBD7, 0xCC0, 0xCC2, in 0xCC7..0xCC8,
    in 0xCCA..0xCCB, in 0xCD5..0xCD6, 0xD3E, 0xD57, 0xDCF, 0xDDF, 0x1715, 0x1734,
    0x1B35, 0x1B3B, 0x1B3D, in 0x1B43..0x1B44, 0x1BAA, in 0x1BF2..0x1BF3,
    in 0x302E..0x302F, 0xA953, 0xA9C0, 0x111C0, 0x11235, 0x1133E, 0x1134D, 0x11357,
    0x113B8, 0x113C2, 0x113C5, in 0x113C7..0x113C9, 0x113CF, 0x114B0, 0x114BD,
    0x115AF, 0x116B6, 0x11930, 0x1193D, 0x11F41, in 0x16FF0..0x16FF1,
    in 0x1D165..0x1D166, in 0x1D16D..0x1D172 -> true
    else -> Character.getType(cp) in Character.NON_SPACING_MARK.toInt()..Character.ENCLOSING_MARK.toInt()
}

private fun isPrepend(cp: Int) = when (cp) {
    in 0x600..0x605, 0x6DD, 0x70F, in 0x890..0x891, 0x8E2, 0xD4E, 0x110BD, 0x110CD,
    0x111C2, 0x111C3, 0x113D1, 0x1193F, 0x11941, 0x11A3A, in 0x11A84..0x11A89, 0x11D46, 0x11F02 -> true
    else -> false
}

private fun isSpacingMark(cp: Int) = when (cp) {
    0xE33, 0xEB3 -> true
    0x102B, 0x102C, 0x1038, in 0x1062..0x1064, in 0x1067..0x106D, 0x1083,
    in 0x1087..0x108C, 0x108F, in 0x109A..0x109C, 0x1A61, 0x1A63, 0x1A64,
    0xAA7B, 0xAA7D, 0x11720, 0x11721 -> false
    else -> Character.getType(cp) == Character.COMBINING_SPACING_MARK.toInt()
}

internal fun nextGraphemeEnd(text: CharSequence, from: Int, to: Int): Int {
    if (from + 1 == to || text[from].code < 128 && text[from + 1].code < 128) return from + 1

    var base = from
    var cp = Character.codePointAt(text, base)
    while (isPrepend(cp)) {
        base += Character.charCount(cp)
        if (base == to) return to
        cp = Character.codePointAt(text, base)
    }
    var i = base + Character.charCount(cp)
    if (i == to && base == from) return to
    var pictograph = Character.isExtendedPictographic(cp)
    // unicode-segmentation treats most unassigned characters and two Ahom vowels as bases.
    val ordinary = !Character.isDefined(cp) && cp != 0x2065 && cp !in 0xFFF0..0xFFF8 && cp !in 0xE0000..0xE0FFF
    if (!pictograph && !ordinary && cp !in 0x11720..0x11721) {
        val matcher = GRAPHEME.matcher(text).region(from, to)
        matcher.lookingAt()
        val end = matcher.end()
        while (i < end) {
            val c = Character.codePointAt(text, i)
            if (c in 0x11720..0x11721) return i
            i += Character.charCount(c)
        }
        return end
    }

    // JBR checks GB11 only against the first code point of a cluster.
    while (i < to) {
        val c = Character.codePointAt(text, i)
        when {
            c == 0x200D && pictograph && i + 1 < to && Character.isExtendedPictographic(Character.codePointAt(text, i + 1)) -> {
                i += 1 + Character.charCount(Character.codePointAt(text, i + 1))
                continue
            }
            isExtend(c) -> Unit
            c == 0x200D || isSpacingMark(c) -> pictograph = false
            else -> break
        }
        i += Character.charCount(c)
    }
    return i
}

// Typst checks math identifiers in reverse. unicode-segmentation 1.12 carries Indic linkers backwards.
private fun isConsonant(cp: Int) = when (cp) {
    in 0x915..0x939, in 0x958..0x95F, in 0x978..0x97F, in 0x995..0x9A8, in 0x9AA..0x9B0,
    0x9B2, in 0x9B6..0x9B9, in 0x9DC..0x9DD, 0x9DF, in 0x9F0..0x9F1, in 0xA95..0xAA8,
    in 0xAAA..0xAB0, in 0xAB2..0xAB3, in 0xAB5..0xAB9, 0xAF9, in 0xB15..0xB28,
    in 0xB2A..0xB30, in 0xB32..0xB33, in 0xB35..0xB39, in 0xB5C..0xB5D, 0xB5F, 0xB71,
    in 0xC15..0xC28, in 0xC2A..0xC39, in 0xC58..0xC5A, in 0xD15..0xD3A -> true
    else -> false
}

internal fun isSingleMathGrapheme(text: CharSequence, from: Int, to: Int): Boolean {
    val boundary = nextGraphemeEnd(text, from, to)
    if (boundary == to) return true
    if (text[boundary].code !in 0x915..0xD3A) return false
    var last = -1
    var linker = false
    var linked = false
    var i = from
    while (i < to) {
        val cp = Character.codePointAt(text, i)
        when {
            isConsonant(cp) -> {
                last = i
                linked = linker
                linker = false
            }
            last < 0 -> if (!isPrepend(cp)) return false
            cp == 0x94D || cp == 0x9CD || cp == 0xACD || cp == 0xB4D || cp == 0xC4D || cp == 0xD4D -> linker = true
            cp == 0x200C || cp != 0x200D && !isExtend(cp) -> break
        }
        i += Character.charCount(cp)
    }
    return linked && nextGraphemeEnd(text, last, to) == to
}

package dev.thynanami.idea.typst.psi.lexer

import dev.thynanami.idea.typst.psi.renderDiagnostic

// Keep the lexer and the error renderer in sync without allocating per-number state.
internal inline fun <T> CharSequence.scanNumber(
    start: Int,
    end: Int,
    result: (base: Int, float: Boolean, validExponent: Boolean, suffix: Int, next: Int) -> T,
): T {
    val prefix = if (this[start] == '0' && start + 1 < end) this[start + 1] else null
    val base = when (prefix) {
        'b' -> 2
        'o' -> 8
        'x' -> 16
        else -> 10
    }
    var cursor = start + if (base == 10) 1 else 2
    if (base == 16) {
        while (cursor < end && this[cursor].isAsciiAlphanumeric()) cursor++
    } else {
        while (cursor < end && this[cursor] in '0'..'9') cursor++
    }

    var float = this[start] == '.'
    var valid = true
    if (base == 10) {
        if (!float && cursor < end && this[cursor] == '.' && !startsWith("..", cursor) &&
            (cursor + 1 == end || !isIdentifierStart(Character.codePointAt(this, cursor + 1)))
        ) {
            cursor++
            float = true
            while (cursor < end && this[cursor] in '0'..'9') cursor++
        }
        if (cursor < end && this[cursor] in "eE" && !startsWith("em", cursor)) {
            cursor++
            float = true
            if (cursor < end && this[cursor] in "+-") cursor++
            val digits = cursor
            while (cursor < end && this[cursor] in '0'..'9') cursor++
            valid = cursor > digits
        }
    }

    val suffix = cursor
    while (cursor < end && (this[cursor].isAsciiAlphanumeric() || this[cursor] == '%')) cursor++
    return result(base, float, valid, suffix, cursor)
}

internal fun CharSequence.isNumberSuffix(start: Int, end: Int) =
    end - start <= 3 && when (subSequence(start, end).toString()) {
        "pt", "mm", "cm", "in", "deg", "rad", "em", "fr", "%" -> true
        else -> false
    }

internal fun CharSequence.numberError(start: Int, end: Int) = scanNumber(start, end) { base, _, valid, split, _ ->
    val number = subSequence(start, split)
    val suffix = subSequence(split, end)
    val suffixError = if (suffix.isNotEmpty() && !isNumberSuffix(split, end)) {
        "invalid number suffix: `$suffix`"
    } else null
    if (base == 10) {
        if (valid) renderDiagnostic(checkNotNull(suffixError))
        else renderDiagnostic("invalid floating point number: `$number`", listOfNotNull(suffixError))
    } else {
        val name = when (base) {
            2 -> "binary"
            8 -> "octal"
            else -> "hexadecimal"
        }
        val value = subSequence(start + 2, split).toString().toLongOrNull(base)
        val message = when {
            split == start + 2 -> "expected a${if (base == 8) "n" else ""} $name number"
            value == null -> "invalid $name number: `$number`"
            else -> "$name numbers cannot have a suffix"
        }
        val hint = suffixError ?: value?.let { "try using a decimal number: `$value$suffix`" }
        renderDiagnostic(message, listOfNotNull(hint))
    }
}

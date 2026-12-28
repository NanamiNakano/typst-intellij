package dev.thynanami.idea.typst.psi.tree

import dev.thynanami.idea.typst.psi.PsiLabel
import dev.thynanami.idea.typst.psi.PsiStr

val PsiLabel.value: String get() = text.removeSurrounding("<", ">")

private fun String.unicodeScalar(): String? {
    val codePoint = toIntOrNull(16) ?: return null
    return if (Character.isValidCodePoint(codePoint) && codePoint !in 0xD800..0xDFFF) {
        Character.toString(codePoint)
    } else null
}

val PsiStr.value: String get() = text.decodeStringLiteral()

private val ESCAPE = Regex("""\\(?:[nrt"\\]|u\{([0-9a-fA-F]*)}?)""")

// Duplicate dictionary keys must compare by the same decoded value as PsiStr.
internal fun String.decodeStringLiteral(): String {
    val unquoted = removeSurrounding("\"")
    if ('\\' !in unquoted) return unquoted
    return ESCAPE.replace(unquoted) { match ->
        when (val c = match.value[1]) {
            'n' -> "\n"
            'r' -> "\r"
            't' -> "\t"
            'u' -> match.groupValues[1].unicodeScalar() ?: match.value
            else -> c.toString()
        }
    }
}

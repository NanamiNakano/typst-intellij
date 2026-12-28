package dev.thynanami.idea.typst.psi

import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

// IntelliJ displays a single description for each PsiErrorElement or warning.
internal fun renderDiagnostic(message: String, hints: List<String> = emptyList()) = buildString {
    append(message.replaceFirstChar { it.uppercaseChar() })
    for (hint in hints) append("\nHint: ").append(hint)
}

internal data class Hint(val message: String, val range: TextRange? = null)

internal data class SyntaxWarning(val range: TextRange, val message: String, val hints: List<Hint>) {
    val description get() = renderDiagnostic(message, hints.map { it.message })
}

// Warnings leave the original PSI intact. Derive them only from completed nodes.
internal fun syntaxWarning(node: ASTNode): SyntaxWarning? = when (node.elementType) {
    Kind.STRONG -> emptyEmphasis(node, "**", "stars")
    Kind.EMPH -> emptyEmphasis(node, "__", "underscores")
    Kind.RAW -> rawWarning(node)
    else -> null
}

private fun emptyEmphasis(node: ASTNode, delimiter: String, name: String): SyntaxWarning? {
    if (node.textLength != 2 || node.text != delimiter) return null
    val hint = Hint("using multiple consecutive $name (e.g. $delimiter) has no additional effect")
    return SyntaxWarning(node.textRange, "no text within $name", listOf(hint))
}

// Typst 0.15 warns when a future whitespace-delimited language tag would
// differ from the identifier it currently recognizes.
private fun rawWarning(node: ASTNode): SyntaxWarning? {
    val opener = node.firstChildNode
    if (opener.textLength < 3) return null
    val tag = opener.treeNext.takeIf { it.elementType == Kind.RAW_LANG }
    val start = opener.textRange.endOffset
    val tagEnd = tag?.textRange?.endOffset ?: start
    val close = node.lastChildNode.startOffset
    val text = node.psi.containingFile.viewProvider.contents
    var end = tagEnd
    while (end < close && text[end] != '`' && !isRustWhitespace(text[end].code)) end++

    return when {
        tag != null && tagEnd == close -> SyntaxWarning(
            node.textRange, "empty raw text",
            listOf(
                Hint("Typst is treating `${tag.text}` as the language tag"),
                Hint("to treat this as text, add a space after the initial backticks", tag.textRange),
            ),
        )
        end == tagEnd -> null
        tag == null -> SyntaxWarning(
            TextRange(start, end), "no whitespace before raw text",
            listOf(
                Hint("in the next version of Typst, this text will be treated as the language tag for this element"),
                Hint("to avoid this, add a space after the initial backticks"),
            ),
        )
        else -> SyntaxWarning(
            TextRange(start, end), "no whitespace between language tag and raw text",
            listOf(
                Hint("currently, Typst is treating `${tag.text}` as the language tag"),
                Hint("in the next version of Typst, this will change and we will treat all text until the first whitespace as the language tag"),
                Hint("if the current behavior is correct, please add a space after `${tag.text}`", tag.textRange),
                Hint("otherwise, add a space or newline after the initial backticks", tag.textRange),
            ),
        )
    }
}

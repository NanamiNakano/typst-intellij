package dev.thynanami.idea.typst.psi

import com.intellij.lang.ASTNode
import com.intellij.openapi.util.ModificationTracker
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private const val HINT_SEPARATOR = "\nHint: "

// IntelliJ displays a single description for each PsiErrorElement or warning.
internal fun renderDiagnostic(message: String, hints: List<String> = emptyList()) =
    diagnosticTitle(message).withHints(hints) { it }

private fun diagnosticTitle(message: String) = message.replaceFirstChar { it.uppercaseChar() }

private inline fun <T> String.withHints(hints: List<T>, text: (T) -> String): String {
    if (hints.isEmpty()) return this
    return buildString {
        append(this@withHints)
        for (hint in hints) append(HINT_SEPARATOR).append(text(hint))
    }
}

data class Hint(val message: String, val range: TextRange? = null)

/** Diagnostic and hint ranges use absolute UTF-16 offsets in the containing file. */
data class SyntaxDiagnostic(
    val isError: Boolean,
    val range: TextRange,
    val message: String,
    val hints: List<Hint>,
) {
    internal val title get() = diagnosticTitle(message)
    val description get() = title.withHints(hints) { it.message }
}

data class Diagnosis(val errors: Boolean = false, val warnings: Boolean = false) {
    val either get() = errors || warnings
    val both get() = errors && warnings

    infix fun or(other: Diagnosis) = Diagnosis(errors || other.errors, warnings || other.warnings)
}

/** Whether this subtree contains errors or warnings, without rendering messages or hints. */
val PsiElement.diagnosis: Diagnosis get() = subtreeDiagnostics.diagnosis

/** Errors and warnings in this subtree, each in source order. Cached until the file changes. */
fun PsiElement.errorsAndWarnings(): Pair<List<SyntaxDiagnostic>, List<SyntaxDiagnostic>> = subtreeDiagnostics.details

/** Only the diagnostic attached to this node. Suitable for per-element highlighting. */
val PsiElement.syntaxDiagnostic: SyntaxDiagnostic? get() = if (node.hasDiagnostic()) node.diagnostic() else null

private data class SubtreeDiagnostics(val nodes: List<ASTNode>) {
    val diagnosis = Diagnosis(
        errors = nodes.any { it.elementType == TokenType.ERROR_ELEMENT },
        warnings = nodes.any { it.elementType != TokenType.ERROR_ELEMENT },
    )
    val details by lazy { nodes.asSequence().map { it.diagnostic() }.partition { it.isError } }
}

private val NO_DIAGNOSTICS = SubtreeDiagnostics(emptyList())

private val PsiElement.subtreeDiagnostics: SubtreeDiagnostics
    get() {
        if (node.elementType is SyntaxTokenType) return NO_DIAGNOSTICS
        return CachedValuesManager.getCachedValue(this) {
            // A rejected expression is one error. Raw tokens cannot carry nested diagnostics.
            val nodes = SyntaxTraverser.astTraverser(node)
                .expandTypes { it != TokenType.ERROR_ELEMENT && it != Kind.RAW }
                .filter { it.hasDiagnostic() }.toList()
            val result = if (nodes.isEmpty()) NO_DIAGNOSTICS else SubtreeDiagnostics(nodes)
            // Edits before this subtree can shift every range without replacing the node.
            CachedValueProvider.Result.create(result, ModificationTracker(containingFile::getModificationStamp))
        }
    }

private fun PsiErrorElement.syntaxError(): SyntaxDiagnostic {
    // PsiBuilder stores a single string. Decoded dictionary keys can themselves contain the separator.
    val description = errorDescription.replaceFirstChar { it.lowercaseChar() }
    if (HINT_SEPARATOR !in description || description.startsWith("duplicate key: ")) {
        return SyntaxDiagnostic(true, textRange, description, emptyList())
    }
    val parts = description.split(HINT_SEPARATOR)
    return SyntaxDiagnostic(true, textRange, parts.first(), parts.drop(1).map { Hint(it) })
}

private fun warning(range: TextRange, message: String, hints: List<Hint>) =
    SyntaxDiagnostic(false, range, message, hints)

// Check only local tokens. An unclosed emphasis has an error in place of its opener.
private fun ASTNode.hasDiagnostic(): Boolean = when (elementType) {
    TokenType.ERROR_ELEMENT -> true
    Kind.STRONG -> isEmptyEmphasis(Kind.STAR)
    Kind.EMPH -> isEmptyEmphasis(Kind.UNDERSCORE)
    Kind.RAW -> rawWarningToken() != null
    else -> false
}

private fun ASTNode.isEmptyEmphasis(delimiter: IElementType) =
    textLength == 2 && firstChildNode.elementType == delimiter && lastChildNode.elementType == delimiter

private fun ASTNode.diagnostic(): SyntaxDiagnostic = when (elementType) {
    TokenType.ERROR_ELEMENT -> (psi as PsiErrorElement).syntaxError()
    Kind.STRONG -> emptyEmphasis(this, "**", "stars")
    Kind.EMPH -> emptyEmphasis(this, "__", "underscores")
    Kind.RAW -> rawWarning(this)
    else -> error("Unexpected diagnostic on $elementType")
}

private fun emptyEmphasis(node: ASTNode, delimiter: String, name: String): SyntaxDiagnostic {
    val hint = Hint("using multiple consecutive $name (e.g. $delimiter) has no additional effect")
    return warning(node.textRange, "no text within $name", listOf(hint))
}

// Typst 0.15 warns when a future whitespace-delimited language tag would
// differ from the identifier it currently recognizes.
private fun ASTNode.rawWarningToken(): ASTNode? {
    val opener = firstChildNode
    if (opener.textLength < 3) return null
    val tag = opener.treeNext?.takeIf { it.elementType == Kind.RAW_LANG }
    val body = (tag ?: opener).treeNext ?: return null
    if (tag != null && body.elementType == Kind.RAW_DELIM) return body
    if (body.elementType != Kind.TEXT) return null
    val first = body.chars.first()
    return body.takeUnless { first == '`' || isRustWhitespace(first.code) }
}

private fun rawWarning(node: ASTNode): SyntaxDiagnostic {
    val body = checkNotNull(node.rawWarningToken())
    val tag = body.treePrev.takeIf { it.elementType == Kind.RAW_LANG }
    if (tag != null && body.elementType == Kind.RAW_DELIM) {
        return warning(
            node.textRange, "empty raw text",
            listOf(
                Hint("Typst is treating `${tag.text}` as the language tag"),
                Hint("to treat this as text, add a space after the initial backticks", tag.textRange),
            ),
        )
    }
    val text = body.chars
    var length = 0
    while (length < text.length && text[length] != '`' && !isRustWhitespace(text[length].code)) length++
    val bodyStart = body.startOffset
    val range = TextRange(tag?.startOffset ?: bodyStart, bodyStart + length)
    return when {
        tag == null -> warning(
            range, "no whitespace before raw text",
            listOf(
                Hint("in the next version of Typst, this text will be treated as the language tag for this element"),
                Hint("to avoid this, add a space after the initial backticks"),
            ),
        )
        else -> warning(
            range, "no whitespace between language tag and raw text",
            listOf(
                Hint("currently, Typst is treating `${tag.text}` as the language tag"),
                Hint("in the next version of Typst, this will change and we will treat all text until the first whitespace as the language tag"),
                Hint("if the current behavior is correct, please add a space after `${tag.text}`", tag.textRange),
                Hint("otherwise, add a space or newline after the initial backticks", tag.textRange),
            ),
        )
    }
}

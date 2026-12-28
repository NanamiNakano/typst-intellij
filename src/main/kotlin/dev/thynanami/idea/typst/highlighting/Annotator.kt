package dev.thynanami.idea.typst.highlighting

import com.intellij.codeInsight.highlighting.HighlightErrorFilter
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.text.HtmlBuilder
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.TokenType
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.tree.*
import com.intellij.lang.annotation.Annotator as PlatformAnnotator
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private val inlineCode = Regex("`([^`\r\n]+)`")

private val PsiErrorElement.needsRichTooltip: Boolean
    get() = language == TypstLanguage && errorDescription.let { '\n' in it || '`' in it }

// Leave plain errors to IntelliJ. The annotator supplies tooltips with line breaks and inline code.
class ErrorFilter : HighlightErrorFilter(), DumbAware {
    override fun shouldHighlightErrorElement(element: PsiErrorElement) = !element.needsRichTooltip
}

private fun HtmlBuilder.appendMessage(message: String) {
    if ('`' !in message) {
        append(message)
        return
    }
    var start = 0
    for (match in inlineCode.findAll(message)) {
        append(message.substring(start, match.range.first))
        append(HtmlChunk.text(match.groupValues[1]).code())
        start = match.range.last + 1
    }
    append(message.substring(start))
}

private fun SyntaxDiagnostic.tooltip(): String {
    val html = HtmlBuilder()
    html.appendMessage(title)
    for (hint in hints) {
        html.br().append(HtmlChunk.text("Hint:").bold()).append(" ")
        html.appendMessage(hint.message)
    }
    return html.wrapWithHtmlBody().toString()
}

class Annotator : PlatformAnnotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element is PsiErrorElement && !element.needsRichTooltip) return
        element.syntaxDiagnostic?.let { diagnostic ->
            val severity = if (diagnostic.isError) HighlightSeverity.ERROR else HighlightSeverity.WARNING
            val description = if (element is PsiErrorElement) element.errorDescription else diagnostic.description
            val annotation = holder.newAnnotation(severity, description)
                .range(diagnostic.range)
                .tooltip(diagnostic.tooltip())
            if (diagnostic.range.isEmpty) {
                when (element.containingFile.viewProvider.contents.getOrNull(diagnostic.range.startOffset)) {
                    null, '\n', '\r' -> annotation.afterEndOfLine()
                }
            }
            annotation.create()
            if (diagnostic.isError) return
        }
        val tag = contextualTag(element) ?: return
        if (element.textLength == 0) return
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION).textAttributes(tag.key).create()
    }
}

internal fun contextualTag(element: PsiElement): Tag? {
    // PsiBuilder retains tokens from rejected expressions under a single error.
    if (element.node.treeParent?.elementType == TokenType.ERROR_ELEMENT) return null
    return when (element) {
        is PsiStrong -> Tag.Strong
        is PsiEmph -> Tag.Emph
        is PsiRaw -> Tag.Raw
        is PsiRef -> Tag.Ref
        is PsiHeading -> Tag.Heading
        is PsiMarkup if element.parent is PsiTermItem && element.isFollowedByColon -> Tag.ListTerm
        is PsiMathShorthand -> Tag.Escape
        is PsiUnderscore if element.parent is PsiMathAttach -> Tag.MathOperator
        is PsiIdent -> if (element.isShowFunction()) Tag.Function else null
        else -> contextualTokenTag(element)
    }
}

private fun contextualTokenTag(token: PsiElement): Tag? = when (token.syntaxKind) {
    Kind.LIST_MARKER, Kind.ENUM_MARKER, Kind.TERM_MARKER -> Tag.ListMarker
    Kind.LEFT_PAREN, Kind.RIGHT_PAREN -> when (token.parent) {
        is PsiMath -> Tag.MathGroupingParens
        is PsiMathArgs -> Tag.Punctuation
        else -> null
    }
    Kind.LEFT_BRACKET, Kind.RIGHT_BRACKET -> {
        val block = token.parent
        if ((block.parent as? PsiRef)?.supplement === block) Tag.Punctuation else null
    }
    Kind.COMMA, Kind.SEMICOLON, Kind.COLON, Kind.DOT -> Tag.Punctuation
    Kind.STAR if token.parent !is PsiStrong -> Tag.Operator
    Kind.SLASH -> if (token.parent is PsiMathFrac) Tag.MathOperator else Tag.Operator
    Kind.HASH -> hashTag(token.nextSignificantSibling)
    else -> null
}

private val PsiElement.isFollowedByColon: Boolean get() = nextSignificantSibling?.syntaxKind == Kind.COLON

private fun PsiIdent.isShowFunction(): Boolean {
    var expression: PsiElement = this
    while (expression.parent is PsiFieldAccess) expression = expression.parent
    if (expression.parent !is PsiShowRule) return false
    // In "show ns.heading: style.bold" only heading, style and bold are functions.
    if (expression.isFollowedByColon) return expression.rightmostLeaf === this
    if (expression.prevSignificantSibling?.syntaxKind != Kind.COLON) return false
    while (expression is PsiFieldAccess) expression = expression.target ?: return false
    return expression is PsiIdent
}

// The lexer handles ordinary hashes. Bare labels and equations only color a hash
// when a surrounding field access or call makes the expression embeddable.
private fun hashTag(expression: PsiElement?): Tag? {
    if (expression !is PsiFieldAccess && expression !is PsiFuncCall) return null
    return when (expression.leftmostLeaf?.syntaxKind) {
        Kind.LABEL -> Tag.Label
        Kind.DOLLAR -> Tag.MathDelimiter
        else -> null
    }
}

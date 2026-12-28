package dev.thynanami.idea.typst.highlighting

import com.intellij.codeInsight.highlighting.HighlightErrorFilter
import com.intellij.lang.annotation.AnnotationBuilder
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.text.HtmlBuilder
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.tree.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private val inlineCode = Regex("`([^`\r\n]+)`")

private val PsiErrorElement.needsTypstTooltip: Boolean
    get() = ('\n' in errorDescription || '`' in errorDescription) && language == TypstLanguage

// Leave plain errors to IntelliJ. The annotator supplies tooltips with line breaks and inline code.
class TypstErrorFilter : HighlightErrorFilter(), DumbAware {
    override fun shouldHighlightErrorElement(element: PsiErrorElement) = !element.needsTypstTooltip
}

private fun AnnotationHolder.diagnostic(severity: HighlightSeverity, message: String): AnnotationBuilder {
    val html = HtmlBuilder()
    var start = 0
    for (match in inlineCode.findAll(message)) {
        html.append(message.substring(start, match.range.first))
        html.append(HtmlChunk.text(match.groupValues[1]).code())
        start = match.range.last + 1
    }
    html.append(message.substring(start))
    return newAnnotation(severity, message).tooltip(html.wrapWithHtmlBody().toString())
}

class TypstAnnotator : Annotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element is PsiErrorElement && element.needsTypstTooltip) {
            val error = holder.diagnostic(HighlightSeverity.ERROR, element.errorDescription)
            if (element.textLength == 0) {
                when (element.containingFile.viewProvider.contents.getOrNull(element.textOffset)) {
                    null, '\n', '\r' -> error.afterEndOfLine()
                }
            }
            error.create()
            return
        }
        syntaxWarning(element.node)?.let { warning ->
            holder.diagnostic(HighlightSeverity.WARNING, warning.description).range(warning.range).create()
        }
        val tag = contextualTag(element) ?: return
        if (element.textLength == 0) return
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION).textAttributes(tag.key).create()
    }
}

internal fun contextualTag(element: PsiElement): Tag? = when (element) {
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
    Kind.HASH -> hashTag(token.nextSibling)
    else -> null
}

private val PsiElement.isFollowedByColon: Boolean get() = nextSignificantSibling?.syntaxKind == Kind.COLON

private fun PsiIdent.isShowFunction(): Boolean {
    var expression: PsiElement = this
    while (expression.parent is PsiFieldAccess) expression = expression.parent
    val rule = expression.parent as? PsiShowRule ?: return false
    if (expression === rule.selector) {
        if (expression is PsiFieldAccess && expression.field !== this) return false
        return expression.isFollowedByColon
    }
    if (expression !== rule.transform) return false
    while (expression is PsiFieldAccess) expression = expression.target ?: return false
    return expression is PsiIdent
}

private tailrec fun hashTag(expression: PsiElement?): Tag? {
    val target = when (expression) {
        is PsiFieldAccess -> expression.target
        is PsiFuncCall -> expression.callee
        else -> return null
    }
    return when (target) {
        is PsiLabel -> Tag.Label
        is PsiEquation -> Tag.MathDelimiter
        else -> hashTag(target)
    }
}

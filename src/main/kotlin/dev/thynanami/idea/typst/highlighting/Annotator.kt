package dev.thynanami.idea.typst.highlighting

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.DumbAware
import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.tree.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

class TypstAnnotator : Annotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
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
    var expr: PsiElement = this
    while (expr.parent is PsiFieldAccess) expr = expr.parent
    val rule = expr.parent as? PsiShowRule ?: return false
    if (expr === rule.selector) {
        if (expr is PsiFieldAccess && expr.field !== this) return false
        return expr.isFollowedByColon
    }
    if (expr !== rule.transform) return false
    while (expr is PsiFieldAccess) expr = expr.target ?: return false
    return expr is PsiIdent
}

private tailrec fun hashTag(expr: PsiElement?): Tag? {
    val target = when (expr) {
        is PsiFieldAccess -> expr.target
        is PsiFuncCall -> expr.callee
        else -> return null
    }
    return when (target) {
        is PsiLabel -> Tag.Label
        is PsiEquation -> Tag.MathDelimiter
        else -> hashTag(target)
    }
}

package dev.thynanami.idea.typst.highlighting

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.DumbAware
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

class TypstAnnotator : Annotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val tag = contextualTag(element) ?: return
        if (element.textLength == 0) return
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION).textAttributes(tag.key).create()
    }
}

private val PsiElement.kind get() = node.elementType

internal fun contextualTag(element: PsiElement): Tag? = when (element.kind) {
    Kind.STRONG -> Tag.Strong
    Kind.EMPH -> Tag.Emph
    Kind.RAW -> Tag.Raw
    Kind.REF -> Tag.Ref
    Kind.HEADING -> Tag.Heading
    Kind.LIST_MARKER, Kind.ENUM_MARKER, Kind.TERM_MARKER -> Tag.ListMarker
    Kind.MARKUP if element.parent.kind == Kind.TERM_ITEM &&
        PsiTreeUtil.skipWhitespacesAndCommentsForward(element)?.kind == Kind.COLON -> Tag.ListTerm

    Kind.MATH_SHORTHAND -> Tag.Escape
    Kind.LEFT_PAREN, Kind.RIGHT_PAREN -> when (element.parent.kind) {
        Kind.MATH -> Tag.MathGroupingParens
        Kind.MATH_ARGS -> Tag.Punctuation
        else -> null
    }
    Kind.LEFT_BRACKET, Kind.RIGHT_BRACKET -> if (element.parent.parent?.kind == Kind.REF) Tag.Punctuation else null
    Kind.COMMA, Kind.SEMICOLON, Kind.COLON, Kind.DOT -> Tag.Punctuation
    Kind.STAR if element.parent.kind != Kind.STRONG -> Tag.Operator
    Kind.UNDERSCORE if element.parent.kind == Kind.MATH_ATTACH -> Tag.MathOperator
    Kind.SLASH -> if (element.parent.kind == Kind.MATH_FRAC) Tag.MathOperator else Tag.Operator

    Kind.IDENT -> identifierTag(element)
    Kind.HASH -> hashTag(element)
    else -> null
}

private fun identifierTag(ident: PsiElement): Tag? {
    var target = ident
    while (target.parent.kind == Kind.FIELD_ACCESS) target = target.parent
    if (target.parent.kind == Kind.SHOW_RULE) {
        if (PsiTreeUtil.nextCodeLeaf(ident)?.kind == Kind.COLON) return Tag.Function
        var prev = PsiTreeUtil.prevCodeLeaf(ident)
        while (prev?.kind == Kind.DOT) {
            val name = PsiTreeUtil.prevCodeLeaf(prev) ?: break
            if (name.kind != Kind.IDENT) break
            prev = PsiTreeUtil.prevCodeLeaf(name)
        }
        if (prev?.kind == Kind.COLON) return Tag.Function
    }
    return null
}

private fun hashTag(hash: PsiElement): Tag? {
    val expr = hash.nextSibling ?: return null
    if (expr.kind != Kind.FIELD_ACCESS && expr.kind != Kind.FUNC_CALL) return null
    return when (PsiTreeUtil.firstChild(expr).kind) {
        Kind.LABEL -> Tag.Label
        Kind.DOLLAR -> Tag.MathDelimiter
        else -> null
    }
}

package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.PsiTreeUtil
import dev.thynanami.idea.typst.psi.PsiExpr
import dev.thynanami.idea.typst.psi.PsiMarkup
import dev.thynanami.idea.typst.psi.TypstFile
import dev.thynanami.idea.typst.psi.syntaxKind
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

val TypstFile.markup: PsiMarkup get() = firstChild as PsiMarkup

internal val PsiElement.syntaxKind: IElementType get() = node.elementType.syntaxKind

/** Direct PSI children in source order, including leaves, whitespace and comments. */
val PsiElement.childElements: Sequence<PsiElement>
    get() = generateSequence(firstChild) { it.nextSibling }

/** Zero-based position among all children, including trivia. */
val PsiElement.indexInParent: Int
    get() = generateSequence(node.treePrev) { it.treePrev }.count()

val PsiElement.prevSignificantSibling: PsiElement?
    get() = PsiTreeUtil.skipWhitespacesAndCommentsBackward(this)

val PsiElement.nextSignificantSibling: PsiElement?
    get() = PsiTreeUtil.skipWhitespacesAndCommentsForward(this)

internal fun PsiElement.after(marker: IElementType): PsiElement? =
    node.findChildByType(marker)?.psi?.nextSignificantSibling

// In math, an embedded code expression can be preceded by a hash.
internal fun PsiElement.expressionAfter(marker: IElementType): PsiExpr? {
    val operand = after(marker) ?: return null
    return if (operand.syntaxKind == Kind.HASH) operand.nextSibling as? PsiExpr else operand as? PsiExpr
}

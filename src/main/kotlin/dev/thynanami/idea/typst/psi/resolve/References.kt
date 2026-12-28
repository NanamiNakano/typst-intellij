package dev.thynanami.idea.typst.psi.resolve

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiPolyVariantReferenceBase
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.ResolveResult
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.tree.*

internal fun PsiLeafExpr.identifierReference(): PsiReference? {
    if (this is PsiDeclaration) return null
    return when (val owner = parent) {
        is PsiErrorElement, is PsiImportItem -> null
        is PsiFieldAccess if owner.field === this -> FieldReference(this, owner.target)
        is PsiMathFieldAccess if owner.field === this -> FieldReference(this, owner.target)
        is PsiNamed if owner.name === this -> owner.keyReference(this)
        else -> IdentifierReference(this)
    }
}

private fun PsiNamed.keyReference(key: PsiLeafExpr): PsiReference? {
    argumentCallee?.let { return NamedArgumentReference(key, it) }
    return destructuringSource?.let { FieldReference(key, it) }
}

private class IdentifierReference(element: PsiLeafExpr) :
    PsiReferenceBase<PsiLeafExpr>(element, TextRange(0, element.textLength), true) {
    override fun resolve() = element.resolveName(canonicalText)
}

private class FieldReference(element: PsiLeafExpr, private val target: PsiExpr?) :
    PsiPolyVariantReferenceBase<PsiLeafExpr>(element, TextRange(0, element.textLength), true) {
    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        PsiElementResolveResult.createResults(ValueResolver().fields(target, canonicalText))
}

private class NamedArgumentReference(element: PsiLeafExpr, private val callee: PsiExpr) :
    PsiPolyVariantReferenceBase<PsiLeafExpr>(element, TextRange(0, element.textLength), true) {
    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        PsiElementResolveResult.createResults(ValueResolver().namedParameters(callee, canonicalText))
}

internal fun PsiRefMarker.labelReference(): PsiReference? =
    if (parent is PsiRef) LabelReference(this, TextRange(1, textLength)) else null

internal fun PsiLabel.labelReference(): PsiReference? =
    if (this is PsiDeclaration || parent is PsiErrorElement) null else LabelReference(this, TextRange(1, textLength - 1))

private class LabelReference(element: PsiElement, range: TextRange) :
    PsiPolyVariantReferenceBase<PsiElement>(element, range, true) {
    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        PsiElementResolveResult.createResults(element.containingFile.labelDeclarations[canonicalText])
}

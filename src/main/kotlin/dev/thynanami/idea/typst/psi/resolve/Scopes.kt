package dev.thynanami.idea.typst.psi.resolve

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.ResolveState
import com.intellij.psi.scope.PsiScopeProcessor
import com.intellij.psi.util.PsiTreeUtil
import dev.thynanami.idea.typst.psi.IMPORT_NAME

internal fun PsiElement.resolveName(name: String): PsiElement? {
    val processor = NameProcessor(name)
    PsiTreeUtil.treeWalkUp(processor, this, containingFile, ResolveState.initial())
    return processor.result
}

private class NameProcessor(private val name: String) : PsiScopeProcessor {
    var result: PsiElement? = null
        private set

    override fun execute(element: PsiElement, state: ResolveState): Boolean {
        val candidate = state[IMPORT_NAME] ?: (element as? PsiNamedElement)?.name
        if (candidate != name) return true
        result = element
        return false
    }

    override fun executeForUnresolved() = false
}

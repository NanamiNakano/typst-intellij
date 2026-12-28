package dev.thynanami.idea.typst.psi

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.Key
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiNameIdentifierOwner
import com.intellij.psi.ResolveState
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.TokenType
import com.intellij.psi.scope.PsiScopeProcessor
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import dev.thynanami.idea.typst.psi.tree.*
import dev.thynanami.idea.typst.psi.tree.name as closureName

interface PsiDeclaration : PsiNameIdentifierOwner {
    override fun getNameIdentifier(): PsiElement = this
}

internal class PsiIdentDeclaration(type: IElementType, text: CharSequence) : PsiIdent(type, text), PsiDeclaration {
    override fun getName() = text
    override fun setName(name: String): PsiElement = replaceWithText(name).psi
}

internal class PsiLabelDeclaration(type: IElementType, text: CharSequence) : PsiLabel(type, text), PsiDeclaration {
    override fun getName() = value
    override fun getTextOffset() = startOffset + 1
    override fun setName(name: String): PsiElement = replaceWithText("<$name>").psi
}

internal class PsiStringKey(type: IElementType, text: CharSequence) : PsiStr(type, text), PsiDeclaration {
    override fun getName() = value
    override fun getTextOffset() = startOffset + 1
    override fun setName(name: String): PsiElement = replaceWithText("\"$name\"").psi
}

abstract class WrapperElement(node: ASTNode) : ASTWrapperPsiElement(node) {
    override fun processDeclarations(
        processor: PsiScopeProcessor,
        state: ResolveState,
        lastParent: PsiElement?,
        place: PsiElement,
    ): Boolean {
        return when (this) {
            is PsiCodeBlock, is PsiContentBlock, is PsiContextual ->
                lastParent == null || processScope(processor, state, place)
            is PsiClosure if lastParent != null && lastParent === body -> {
                if (!processScope(processor, state, place)) return false
                if (!params.bindings.all { processor.execute(it, state) }) return false
                closureName?.let { processor.execute(it, state) } ?: true
            }
            is PsiForLoop if lastParent != null && lastParent === body -> bindings.all { processor.execute(it, state) }
            is PsiLetBinding if lastParent == null -> bindings.all { processor.execute(it, state) }
            is PsiModuleImport if lastParent == null -> processImports(processor, state)
            else -> true
        }
    }
}

internal fun PsiElement.processScope(processor: PsiScopeProcessor, state: ResolveState, place: PsiElement): Boolean {
    val offset = place.textRange.startOffset
    for (statement in declarationStatements.asReversed()) {
        ProgressManager.checkCanceled()
        if (statement.textRange.endOffset > offset) continue
        if (!statement.processDeclarations(processor, state, null, place)) return false
    }
    return true
}

private val PsiElement.declarationStatements: List<PsiElement>
    get() = CachedValuesManager.getCachedValue(this) {
        val statements = SyntaxTraverser.psiTraverser(this)
            .expand { it === this || !it.isScopeBoundary }
            .postOrderDfsTraversal()
            .filter { it is PsiLetBinding || it is PsiModuleImport }
            .toList()
        CachedValueProvider.Result.create(statements, this)
    }

private val PsiElement.isScopeBoundary: Boolean
    get() = when (this) {
        is PsiCodeBlock, is PsiContentBlock, is PsiContextual, is PsiClosure -> true
        is PsiRaw, is PsiErrorElement, is PsiImportItems, is PsiParams -> true
        else -> false
    }

internal val IMPORT_NAME = Key.create<String>("typst.import.name")

private fun PsiModuleImport.processImports(processor: PsiScopeProcessor, state: ResolveState): Boolean {
    for (item in items.toList().asReversed()) {
        val binding = item.boundIdentifier ?: continue
        if (!processor.execute(binding, state)) return false
    }

    val name = boundName
    val target = boundIdentifier ?: source as? PsiStr
    if (name != null && target != null) {
        if (target is PsiIdent && target === source) return true
        if (!processor.execute(target, state.put(IMPORT_NAME, name))) return false
    }
    return !isWildcard || processor.executeForUnresolved()
}

internal val PsiFile.labelDeclarations: Map<String, List<PsiLabel>>
    get() = CachedValuesManager.getCachedValue(this) {
        val labels = SyntaxTraverser.psiTraverser(this)
            .expandTypes { it != TokenType.ERROR_ELEMENT && it != SyntaxKind.RAW }
            .filter(PsiLabel::class.java)
            .filter { it is PsiDeclaration }
            .groupBy { it.value }
        CachedValueProvider.Result.create(labels, this)
    }

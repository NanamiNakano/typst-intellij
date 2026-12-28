package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.lexer.identifierEnd
import dev.thynanami.idea.typst.psi.lexer.isIdentifierStart
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

interface PsiImportItem : PsiElement

val PsiModuleImport.source: PsiExpr? get() = after(Kind.IMPORT) as? PsiExpr
val PsiModuleImport.alias: PsiIdent? get() = after(Kind.AS) as? PsiIdent
val PsiModuleImport.isWildcard: Boolean get() = after(Kind.COLON)?.syntaxKind == Kind.STAR
val PsiModuleImport.items: Sequence<PsiImportItem> get() = importItems?.items.orEmpty()

private val PsiModuleImport.bindingSource: PsiExpr?
    get() {
        // An unfinished `as` still suppresses the implicit name.
        if (node.findChildByType(Kind.AS) != null) return alias
        if (node.findChildByType(Kind.COLON) != null) return null
        val expression = source
        return if (expression is PsiFieldAccess) expression.field else expression
    }

val PsiModuleImport.boundIdentifier: PsiIdent? get() = bindingSource as? PsiIdent
val PsiModuleImport.boundName: String?
    get() = when (val binding = bindingSource) {
        is PsiIdent -> binding.text
        is PsiStr -> binding.value.importName()
        else -> null
    }

private fun String.importName(): String? {
    if (!startsWith('@')) {
        val file = trimEnd('/').substringAfterLast('/')
        return file.substringBeforeLast('.').takeIf { it.isIdentifier() }
    }

    // @namespace/name:major.minor.patch
    val namespace = substringBefore('/', "").drop(1)
    val name = substringAfter('/').substringBefore(':', "")
    val version = substringAfter(':', "").split('.')
    if (!namespace.isIdentifier() || !name.isIdentifier()) return null
    if (version.size != 3 || version.any { it.toUIntOrNull() == null }) return null
    return name
}

private fun String.isIdentifier() =
    isNotEmpty() && isIdentifierStart(codePointAt(0)) && identifierEnd(0, length) == length

val PsiImportItems.items: Sequence<PsiImportItem> get() = childElements.filterIsInstance<PsiImportItem>()
val PsiImportItemPath.segments: Sequence<PsiIdent> get() = childElements.filterIsInstance<PsiIdent>()
val PsiImportItemPath.name: PsiIdent? get() = lastChild as? PsiIdent
val PsiImportItem.alias: PsiIdent? get() = after(Kind.AS) as? PsiIdent

val PsiImportItem.path: PsiImportItemPath
    get() = if (this is PsiRenamedImportItem) importItemPath else this as PsiImportItemPath

val PsiImportItem.originalName: PsiIdent? get() = path.name
val PsiImportItem.boundIdentifier: PsiIdent? get() = if (this is PsiRenamedImportItem) alias else originalName
val PsiImportItem.boundName: String? get() = boundIdentifier?.text

val PsiModuleInclude.source: PsiExpr? get() = expr

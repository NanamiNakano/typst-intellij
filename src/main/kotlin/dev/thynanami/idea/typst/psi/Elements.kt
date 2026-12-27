package dev.thynanami.idea.typst.psi

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.psi.FileViewProvider
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import dev.thynanami.idea.typst.TypstFileType
import dev.thynanami.idea.typst.TypstLanguage

internal val TYPST_FILE = IFileElementType(TypstLanguage)

class TypstFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, TypstLanguage) {
    override fun getFileType() = TypstFileType
}

class SyntaxElementType(constantName: String) : IElementType(syntaxKindName(constantName), TypstLanguage)

class SyntaxTokenType(debugName: String) : IElementType(debugName, TypstLanguage)

private fun syntaxKindName(constantName: String) =
    constantName.lowercase().split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

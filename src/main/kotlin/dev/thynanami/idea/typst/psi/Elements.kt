package dev.thynanami.idea.typst.psi

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.psi.FileViewProvider
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.ILeafElementType
import dev.thynanami.idea.typst.TypstFileType
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.parser.TextElementType
import dev.thynanami.idea.typst.psi.tree.createTypstLeaf

internal val TYPST_FILE = IFileElementType(TypstLanguage)

class TypstFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, TypstLanguage) {
    override fun getFileType() = TypstFileType
}

class SyntaxElementType(constantName: String) : IElementType(syntaxKindName(constantName), TypstLanguage) {
    // Typst ends an empty group before the pending whitespace and comments.
    override fun isLeftBound() = true
}

open class SyntaxTokenType(debugName: String) : IElementType(debugName, TypstLanguage), ILeafElementType {
    override fun createLeafNode(leafText: CharSequence) = createTypstLeaf(leafText)

    companion object {
        @JvmStatic
        fun create(debugName: String): SyntaxTokenType =
            if (debugName == "Text") TextElementType() else SyntaxTokenType(debugName)
    }
}

internal fun syntaxKindName(constantName: String) =
    constantName.lowercase().split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

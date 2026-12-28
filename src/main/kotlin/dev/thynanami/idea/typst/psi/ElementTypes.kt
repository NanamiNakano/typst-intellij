package dev.thynanami.idea.typst.psi

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.ResolveState
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.impl.source.tree.PsiCommentImpl
import com.intellij.psi.scope.PsiScopeProcessor
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.ILeafElementType
import com.intellij.psi.tree.IReparseableLeafElementType
import dev.thynanami.idea.typst.TypstFileType
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.parser.canReparse
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal val TYPST_FILE = IFileElementType(TypstLanguage)

class TypstFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, TypstLanguage) {
    override fun getFileType() = TypstFileType

    override fun processDeclarations(
        processor: PsiScopeProcessor,
        state: ResolveState,
        lastParent: PsiElement?,
        place: PsiElement,
    ) = processScope(processor, state, place)
}

class SyntaxElementType(constantName: String) : IElementType(syntaxKindName(constantName), TypstLanguage) {
    // Typst ends an empty group before the pending whitespace and comments.
    override fun isLeftBound() = true
}

internal fun syntaxKindName(constantName: String) =
    constantName.lowercase().split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

open class SyntaxTokenType(debugName: String) :
    IElementType(debugName, TypstLanguage), ILeafElementType, IReparseableLeafElementType<ASTNode> {
    override fun createLeafNode(text: CharSequence): LeafPsiElement = when (this) {
        DeclarationType.IDENT -> PsiIdentDeclaration(this, text)
        DeclarationType.LABEL -> PsiLabelDeclaration(this, text)
        DeclarationType.STRING_KEY -> PsiStringKey(this, text)

        Kind.SPACE -> PsiSpace(this, text)
        Kind.PARBREAK -> PsiParbreak(this, text)
        Kind.LINE_COMMENT -> PsiLineComment(this, text)
        Kind.BLOCK_COMMENT -> PsiBlockComment(this, text)
        Kind.SHEBANG -> PsiCommentImpl(this, text)

        Kind.TEXT -> PsiText(this, text)
        Kind.LINEBREAK -> PsiLinebreak(this, text)
        Kind.ESCAPE -> PsiEscape(this, text)
        Kind.SHORTHAND -> PsiShorthand(this, text)
        Kind.SMART_QUOTE -> PsiSmartQuote(this, text)
        Kind.LINK -> PsiLink(this, text)
        Kind.RAW_LANG -> PsiRawLang(this, text)
        Kind.RAW_DELIM -> PsiRawDelim(this, text)
        Kind.LABEL -> PsiLabel(this, text)
        Kind.REF_MARKER -> PsiRefMarker(this, text)

        Kind.MATH_TEXT -> PsiMathText(this, text)
        Kind.MATH_IDENT -> PsiMathIdent(this, text)
        Kind.MATH_SHORTHAND -> PsiMathShorthand(this, text)
        Kind.MATH_ALIGN_POINT -> PsiMathAlignPoint(this, text)
        Kind.MATH_PRIMES -> PsiMathPrimes(this, text)

        Kind.IDENT -> PsiIdent(this, text)
        Kind.UNDERSCORE -> PsiUnderscore(this, text)
        Kind.NONE -> PsiNone(this, text)
        Kind.AUTO -> PsiAuto(this, text)
        Kind.BOOL -> PsiBool(this, text)
        Kind.INT -> PsiInt(this, text)
        Kind.FLOAT -> PsiFloat(this, text)
        Kind.NUMERIC -> PsiNumeric(this, text)
        Kind.STR -> PsiStr(this, text)
        else -> LeafPsiElement(this, text)
    }

    override fun reparseLeaf(leaf: ASTNode, newText: CharSequence): ASTNode? {
        if (leaf !is PsiText || !leaf.canReparse(newText)) return null
        return createLeafNode(newText.toString())
    }
}

// Incremental parsing must distinguish a declaration from a use with identical text.
internal class DeclarationType private constructor(val kind: IElementType) : SyntaxTokenType(kind.toString()) {
    companion object {
        val IDENT = DeclarationType(Kind.IDENT)
        val LABEL = DeclarationType(Kind.LABEL)
        val STRING_KEY = DeclarationType(Kind.STR)
    }
}

internal val IElementType.syntaxKind: IElementType get() = (this as? DeclarationType)?.kind ?: this

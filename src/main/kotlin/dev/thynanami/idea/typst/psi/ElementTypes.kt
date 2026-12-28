package dev.thynanami.idea.typst.psi

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.ResolveState
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.impl.source.tree.PsiCommentImpl
import com.intellij.psi.scope.PsiScopeProcessor
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.ILeafElementType
import dev.thynanami.idea.typst.TypstFileType
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.parser.TextElementType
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

open class SyntaxTokenType(debugName: String) : IElementType(debugName, TypstLanguage), ILeafElementType {
    override fun createLeafNode(text: CharSequence): LeafPsiElement = when (this) {
        DeclarationType.IDENT -> PsiIdentDeclaration(text)
        DeclarationType.LABEL -> PsiLabelDeclaration(text)
        DeclarationType.STRING_KEY -> PsiStringKey(text)

        Kind.SPACE -> PsiSpace(text)
        Kind.PARBREAK -> PsiParbreak(text)
        Kind.LINE_COMMENT -> PsiLineComment(text)
        Kind.BLOCK_COMMENT -> PsiBlockComment(text)
        Kind.SHEBANG -> PsiCommentImpl(this, text)

        Kind.TEXT -> PsiText(text)
        Kind.LINEBREAK -> PsiLinebreak(text)
        Kind.ESCAPE -> PsiEscape(text)
        Kind.SHORTHAND -> PsiShorthand(text)
        Kind.SMART_QUOTE -> PsiSmartQuote(text)
        Kind.LINK -> PsiLink(text)
        Kind.RAW_LANG -> PsiRawLang(text)
        Kind.RAW_DELIM -> PsiRawDelim(text)
        Kind.LABEL -> PsiLabel(text)
        Kind.REF_MARKER -> PsiRefMarker(text)

        Kind.MATH_TEXT -> PsiMathText(text)
        Kind.MATH_IDENT -> PsiMathIdent(text)
        Kind.MATH_SHORTHAND -> PsiMathShorthand(text)
        Kind.MATH_ALIGN_POINT -> PsiMathAlignPoint(text)
        Kind.MATH_PRIMES -> PsiMathPrimes(text)

        Kind.IDENT -> PsiIdent(text)
        Kind.UNDERSCORE -> PsiUnderscore(text)
        Kind.NONE -> PsiNone(text)
        Kind.AUTO -> PsiAuto(text)
        Kind.BOOL -> PsiBool(text)
        Kind.INT -> PsiInt(text)
        Kind.FLOAT -> PsiFloat(text)
        Kind.NUMERIC -> PsiNumeric(text)
        Kind.STR -> PsiStr(text)
        else -> LeafPsiElement(this, text)
    }

    companion object {
        @JvmStatic
        fun create(debugName: String): SyntaxTokenType =
            if (debugName == "Text") TextElementType() else SyntaxTokenType(debugName)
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

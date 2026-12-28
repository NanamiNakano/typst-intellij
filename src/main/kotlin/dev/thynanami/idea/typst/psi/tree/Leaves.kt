package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.impl.source.tree.PsiCommentImpl
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.PsiExpr
import dev.thynanami.idea.typst.psi.PsiVisitor
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal fun IElementType.createTypstLeaf(text: CharSequence): LeafPsiElement = when (this) {
    Kind.SPACE -> PsiSpace(text)
    Kind.PARBREAK -> PsiParbreak(text)
    Kind.TEXT -> PsiText(text)
    Kind.LINEBREAK -> PsiLinebreak(text)
    Kind.ESCAPE -> PsiEscape(text)
    Kind.SHORTHAND -> PsiShorthand(text)
    Kind.SMART_QUOTE -> PsiSmartQuote(text)
    Kind.LINK -> PsiLink(text)
    Kind.LABEL -> PsiLabel(text)
    Kind.MATH_TEXT -> PsiMathText(text)
    Kind.MATH_IDENT -> PsiMathIdent(text)
    Kind.MATH_SHORTHAND -> PsiMathShorthand(text)
    Kind.MATH_ALIGN_POINT -> PsiMathAlignPoint(text)
    Kind.MATH_PRIMES -> PsiMathPrimes(text)
    Kind.IDENT -> PsiIdent(text)
    Kind.NONE -> PsiNone(text)
    Kind.AUTO -> PsiAuto(text)
    Kind.BOOL -> PsiBool(text)
    Kind.INT -> PsiInt(text)
    Kind.FLOAT -> PsiFloat(text)
    Kind.NUMERIC -> PsiNumeric(text)
    Kind.STR -> PsiStr(text)
    Kind.RAW_LANG -> PsiRawLang(text)
    Kind.RAW_DELIM -> PsiRawDelim(text)
    Kind.UNDERSCORE -> PsiUnderscore(text)
    Kind.LINE_COMMENT -> PsiLineComment(text)
    Kind.BLOCK_COMMENT -> PsiBlockComment(text)
    Kind.SHEBANG -> PsiCommentImpl(this, text)
    else -> LeafPsiElement(this, text)
}

sealed class PsiLeafWhiteSpace(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiWhiteSpace {
    override fun accept(visitor: PsiElementVisitor) = visitor.visitWhiteSpace(this)
}

class PsiSpace internal constructor(text: CharSequence) : PsiLeafWhiteSpace(Kind.SPACE, text)
class PsiParbreak internal constructor(text: CharSequence) : PsiLeafWhiteSpace(Kind.PARBREAK, text)

sealed class PsiLeafExpr(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiExpr {
    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is PsiVisitor) visitor.visitExpr(this) else super.accept(visitor)
    }
}

class PsiText internal constructor(text: CharSequence) : PsiLeafExpr(Kind.TEXT, text)
class PsiLinebreak internal constructor(text: CharSequence) : PsiLeafExpr(Kind.LINEBREAK, text)
class PsiEscape internal constructor(text: CharSequence) : PsiLeafExpr(Kind.ESCAPE, text)
class PsiShorthand internal constructor(text: CharSequence) : PsiLeafExpr(Kind.SHORTHAND, text)
class PsiSmartQuote internal constructor(text: CharSequence) : PsiLeafExpr(Kind.SMART_QUOTE, text)
class PsiLink internal constructor(text: CharSequence) : PsiLeafExpr(Kind.LINK, text)
class PsiLabel internal constructor(text: CharSequence) : PsiLeafExpr(Kind.LABEL, text)
class PsiMathText internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_TEXT, text)
class PsiMathIdent internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_IDENT, text)
class PsiMathShorthand internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_SHORTHAND, text)
class PsiMathAlignPoint internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_ALIGN_POINT, text)
class PsiMathPrimes internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_PRIMES, text)
class PsiIdent internal constructor(text: CharSequence) : PsiLeafExpr(Kind.IDENT, text), PsiPattern

sealed class PsiLiteral(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

class PsiNone internal constructor(text: CharSequence) : PsiLiteral(Kind.NONE, text)
class PsiAuto internal constructor(text: CharSequence) : PsiLiteral(Kind.AUTO, text)
class PsiBool internal constructor(text: CharSequence) : PsiLiteral(Kind.BOOL, text)
class PsiInt internal constructor(text: CharSequence) : PsiLiteral(Kind.INT, text)
class PsiFloat internal constructor(text: CharSequence) : PsiLiteral(Kind.FLOAT, text)
class PsiNumeric internal constructor(text: CharSequence) : PsiLiteral(Kind.NUMERIC, text)
class PsiStr internal constructor(text: CharSequence) : PsiLiteral(Kind.STR, text)

class PsiRawLang internal constructor(text: CharSequence) : LeafPsiElement(Kind.RAW_LANG, text)
class PsiRawDelim internal constructor(text: CharSequence) : LeafPsiElement(Kind.RAW_DELIM, text)
class PsiUnderscore internal constructor(text: CharSequence) : LeafPsiElement(Kind.UNDERSCORE, text), PsiPattern

class PsiLineComment internal constructor(text: CharSequence) : PsiCommentImpl(Kind.LINE_COMMENT, text) {
    val content: String get() = text.removePrefix("//")
}

class PsiBlockComment internal constructor(text: CharSequence) : PsiCommentImpl(Kind.BLOCK_COMMENT, text) {
    val content: String get() = text.removeSurrounding("/*", "*/")
}

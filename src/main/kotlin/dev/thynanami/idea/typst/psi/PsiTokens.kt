package dev.thynanami.idea.typst.psi

import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.impl.source.tree.PsiCommentImpl
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.resolve.identifierReference
import dev.thynanami.idea.typst.psi.resolve.labelReference
import dev.thynanami.idea.typst.psi.tree.PsiPattern
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

sealed class PsiLeafWhiteSpace(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiWhiteSpace {
    override fun accept(visitor: PsiElementVisitor) = visitor.visitWhiteSpace(this)
}

class PsiSpace internal constructor(text: CharSequence) : PsiLeafWhiteSpace(Kind.SPACE, text)
class PsiParbreak internal constructor(text: CharSequence) : PsiLeafWhiteSpace(Kind.PARBREAK, text)

class PsiLineComment internal constructor(text: CharSequence) : PsiCommentImpl(Kind.LINE_COMMENT, text) {
    val content: String get() = text.removePrefix("//")
}

class PsiBlockComment internal constructor(text: CharSequence) : PsiCommentImpl(Kind.BLOCK_COMMENT, text) {
    val content: String get() = text.removeSurrounding("/*", "*/")
}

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

class PsiRawLang internal constructor(text: CharSequence) : LeafPsiElement(Kind.RAW_LANG, text)
class PsiRawDelim internal constructor(text: CharSequence) : LeafPsiElement(Kind.RAW_DELIM, text)

open class PsiLabel internal constructor(text: CharSequence, type: IElementType = Kind.LABEL) : PsiLeafExpr(type, text) {
    override fun getReference() = labelReference()
}

class PsiRefMarker internal constructor(text: CharSequence) : LeafPsiElement(Kind.REF_MARKER, text) {
    override fun getReference() = labelReference()
}

class PsiMathText internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_TEXT, text)

class PsiMathIdent internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_IDENT, text) {
    override fun getReference() = identifierReference()
}

class PsiMathShorthand internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_SHORTHAND, text)
class PsiMathAlignPoint internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_ALIGN_POINT, text)
class PsiMathPrimes internal constructor(text: CharSequence) : PsiLeafExpr(Kind.MATH_PRIMES, text)

open class PsiIdent internal constructor(text: CharSequence, type: IElementType = Kind.IDENT) :
    PsiLeafExpr(type, text), PsiPattern {
    override fun getReference() = identifierReference()
}

class PsiUnderscore internal constructor(text: CharSequence) : LeafPsiElement(Kind.UNDERSCORE, text), PsiPattern

sealed class PsiLiteral(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

class PsiNone internal constructor(text: CharSequence) : PsiLiteral(Kind.NONE, text)
class PsiAuto internal constructor(text: CharSequence) : PsiLiteral(Kind.AUTO, text)
class PsiBool internal constructor(text: CharSequence) : PsiLiteral(Kind.BOOL, text)
class PsiInt internal constructor(text: CharSequence) : PsiLiteral(Kind.INT, text)
class PsiFloat internal constructor(text: CharSequence) : PsiLiteral(Kind.FLOAT, text)
class PsiNumeric internal constructor(text: CharSequence) : PsiLiteral(Kind.NUMERIC, text)
open class PsiStr internal constructor(text: CharSequence, type: IElementType = Kind.STR) : PsiLiteral(type, text)

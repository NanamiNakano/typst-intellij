package dev.thynanami.idea.typst.psi

import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.impl.source.tree.PsiCommentImpl
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.resolve.identifierReference
import dev.thynanami.idea.typst.psi.resolve.labelReference
import dev.thynanami.idea.typst.psi.tree.PsiPattern

sealed class PsiLeafWhiteSpace(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiWhiteSpace {
    override fun accept(visitor: PsiElementVisitor) = visitor.visitWhiteSpace(this)
}

class PsiSpace internal constructor(type: IElementType, text: CharSequence) : PsiLeafWhiteSpace(type, text)
class PsiParbreak internal constructor(type: IElementType, text: CharSequence) : PsiLeafWhiteSpace(type, text)

class PsiLineComment internal constructor(type: IElementType, text: CharSequence) : PsiCommentImpl(type, text) {
    val content: String get() = text.removePrefix("//")
}

class PsiBlockComment internal constructor(type: IElementType, text: CharSequence) : PsiCommentImpl(type, text) {
    val content: String get() = text.removeSurrounding("/*", "*/")
}

sealed class PsiLeafExpr(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiExpr {
    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is PsiVisitor) visitor.visitExpr(this) else super.accept(visitor)
    }
}

class PsiText internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiLinebreak internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiEscape internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiShorthand internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiSmartQuote internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiLink internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

class PsiRawLang internal constructor(type: IElementType, text: CharSequence) : LeafPsiElement(type, text)
class PsiRawDelim internal constructor(type: IElementType, text: CharSequence) : LeafPsiElement(type, text)

open class PsiLabel internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text) {
    override fun getReference() = labelReference()
}

class PsiRefMarker internal constructor(type: IElementType, text: CharSequence) : LeafPsiElement(type, text) {
    override fun getReference() = labelReference()
}

class PsiMathText internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

class PsiMathIdent internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text) {
    override fun getReference() = identifierReference()
}

class PsiMathShorthand internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiMathAlignPoint internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)
class PsiMathPrimes internal constructor(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

open class PsiIdent internal constructor(type: IElementType, text: CharSequence) :
    PsiLeafExpr(type, text), PsiPattern {
    override fun getReference() = identifierReference()
}

class PsiUnderscore internal constructor(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiPattern

sealed class PsiLiteral(type: IElementType, text: CharSequence) : PsiLeafExpr(type, text)

class PsiNone internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
class PsiAuto internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
class PsiBool internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
class PsiInt internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
class PsiFloat internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
class PsiNumeric internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)
open class PsiStr internal constructor(type: IElementType, text: CharSequence) : PsiLiteral(type, text)

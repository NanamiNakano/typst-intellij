package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiWhiteSpace
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

val PsiEquation.body: PsiMath get() = math
val PsiEquation.isBlock: Boolean
    get() = firstChild?.nextSibling is PsiWhiteSpace && lastChild?.prevSibling is PsiWhiteSpace

val PsiMath.expressions: Sequence<PsiExpr> get() = childElements.filterIsInstance<PsiExpr>()
val PsiMath.isParenthesized: Boolean
    get() = firstChild?.syntaxKind == Kind.LEFT_PAREN && lastChild?.syntaxKind == Kind.RIGHT_PAREN

val PsiMathFieldAccess.target: PsiExpr? get() = firstChild as? PsiExpr
val PsiMathFieldAccess.field: PsiMathIdent? get() = lastChild as? PsiMathIdent

val PsiMathCall.callee: PsiExpr? get() = firstChild as? PsiExpr
val PsiMathCall.arguments: PsiMathArgs get() = mathArgs

val PsiMathDelimited.open: PsiExpr? get() = firstChild as? PsiExpr
val PsiMathDelimited.body: PsiMath get() = math
val PsiMathDelimited.close: PsiExpr? get() = lastChild as? PsiExpr

val PsiMathAttach.base: PsiExpr? get() = childElements.filterIsInstance<PsiExpr>().firstOrNull()
val PsiMathAttach.bottom: PsiExpr? get() = expressionAfter(Kind.UNDERSCORE)
val PsiMathAttach.top: PsiExpr? get() = expressionAfter(Kind.HAT)
val PsiMathAttach.primes: PsiMathPrimes? get() = base?.nextSibling as? PsiMathPrimes
val PsiMathPrimes.count: Int get() = textLength

val PsiMathFrac.numerator: PsiExpr? get() = childElements.filterIsInstance<PsiExpr>().firstOrNull()
val PsiMathFrac.denominator: PsiExpr? get() = expressionAfter(Kind.SLASH)

val PsiMathRoot.index: Int?
    get() = when (firstChild?.text) {
        "∛" -> 3
        "∜" -> 4
        else -> null
    }
val PsiMathRoot.radicand: PsiExpr? get() = expressionAfter(Kind.ROOT)

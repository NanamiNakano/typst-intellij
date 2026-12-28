package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

val PsiCodeBlock.body: PsiCode get() = code
val PsiCode.expressions: Sequence<PsiExpr> get() = childElements.filterIsInstance<PsiExpr>()
val PsiContentBlock.body: PsiMarkup get() = markup

val PsiArray.items: Sequence<PsiElement> get() = childElements.filter { it is PsiExpr || it is PsiSpread }
val PsiDict.items: Sequence<PsiElement> get() = childElements.filter { it is PsiNamed || it is PsiKeyed || it is PsiSpread }
val PsiDict.keys: Sequence<PsiExpr>
    get() = items.mapNotNull {
        when (it) {
            is PsiNamed -> it.name
            is PsiKeyed -> it.key
            else -> null
        }
    }

val PsiNamed.name: PsiIdent? get() = firstChild as? PsiIdent
val PsiNamed.expression: PsiExpr? get() = expressionAfter(Kind.COLON)
val PsiNamed.argumentCallee: PsiExpr?
    get() = when (val args = parent) {
        is PsiArgs -> (args.parent as? PsiFuncCall)?.callee
        is PsiMathArgs -> (args.parent as? PsiMathCall)?.callee
        else -> null
    }

val PsiKeyed.key: PsiExpr? get() = firstChild as? PsiExpr
val PsiKeyed.expression: PsiExpr? get() = after(Kind.COLON) as? PsiExpr

val PsiFieldAccess.target: PsiExpr? get() = firstChild as? PsiExpr
val PsiFieldAccess.field: PsiIdent? get() = lastChild as? PsiIdent
val PsiFuncCall.callee: PsiExpr? get() = firstChild as? PsiExpr

/** Positional arguments, named arguments and spreads in source order, including trailing content blocks. */
val PsiArgs.items: Sequence<PsiElement> get() = argumentItems()
val PsiMathArgs.items: Sequence<PsiElement> get() = argumentItems()

private fun PsiElement.argumentItems() = childElements.filter { it is PsiExpr || it is PsiNamed || it is PsiSpread }

val PsiSetRule.target: PsiExpr? get() = after(Kind.SET) as? PsiExpr
val PsiSetRule.condition: PsiExpr? get() = after(Kind.IF) as? PsiExpr
val PsiShowRule.selector: PsiExpr? get() = after(Kind.SHOW) as? PsiExpr
val PsiShowRule.transform: PsiExpr? get() = after(Kind.COLON) as? PsiExpr
val PsiContextual.body: PsiExpr? get() = expr

val PsiConditional.condition: PsiExpr? get() = after(Kind.IF) as? PsiExpr
val PsiConditional.ifBody: PsiExpr? get() = condition?.nextSignificantSibling as? PsiExpr
val PsiConditional.elseBody: PsiExpr? get() = after(Kind.ELSE) as? PsiExpr

val PsiWhileLoop.condition: PsiExpr? get() = after(Kind.WHILE) as? PsiExpr
val PsiWhileLoop.body: PsiExpr? get() = condition?.nextSignificantSibling as? PsiExpr

val PsiForLoop.iterable: PsiExpr? get() = after(Kind.IN) as? PsiExpr
val PsiForLoop.body: PsiExpr? get() = iterable?.nextSignificantSibling as? PsiExpr

val PsiFuncReturn.body: PsiExpr? get() = expr

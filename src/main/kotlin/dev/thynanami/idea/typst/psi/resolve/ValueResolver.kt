package dev.thynanami.idea.typst.psi.resolve

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.tree.*

internal class ValueResolver {
    private val active = HashSet<PsiExpr>()
    private val resolved = HashMap<PsiExpr, List<PsiExpr>>()

    fun fields(target: PsiExpr?, name: String): List<PsiDeclaration> =
        values(target).filterIsInstance<PsiDict>().mapNotNull { dict ->
            dict.keys.filterIsInstance<PsiDeclaration>().firstOrNull { it.name == name }
        }

    fun namedParameters(callee: PsiExpr, name: String): List<PsiIdent> =
        values(callee).filterIsInstance<PsiClosure>().mapNotNull { closure ->
            closure.params.namedList.firstOrNull { it.name?.textMatches(name) == true }?.name
        }

    private fun values(expr: PsiExpr?): List<PsiExpr> {
        ProgressManager.checkCanceled()
        if (expr == null) return emptyList()
        resolved[expr]?.let { return it }
        if (active.size >= MAX_DEPTH || !active.add(expr)) return emptyList()
        try {
            val result = resolve(expr).distinct()
            resolved[expr] = result
            return result
        } finally {
            active.remove(expr)
        }
    }

    private fun resolve(expr: PsiExpr): List<PsiExpr> = when (expr) {
        is PsiDict, is PsiClosure -> listOf(expr)
        is PsiIdent, is PsiMathIdent -> identifierValues(expr)
        is PsiParenthesized -> values(expr.expr)
        is PsiFieldAccess -> fieldValues(expr.target, expr.field)
        is PsiMathFieldAccess -> fieldValues(expr.target, expr.field)
        is PsiFuncCall -> returnValues(expr.callee)
        is PsiMathCall -> returnValues(expr.callee)
        is PsiConditional -> values(expr.ifBody) + values(expr.elseBody)
        is PsiCodeBlock -> values(expr.body.expressions.lastOrNull())
        is PsiFuncReturn -> values(expr.body)
        else -> emptyList()
    }

    private fun identifierValues(ident: PsiExpr): List<PsiExpr> {
        val pair = ident.parent as? PsiNamed
        if (pair?.name === ident) return fieldValues(pair.destructuringSource, ident)
        return values(ident.resolveName(ident.text)?.declaredValue)
    }

    private fun fieldValues(target: PsiExpr?, field: PsiExpr?): List<PsiExpr> =
        if (field == null) emptyList() else fields(target, field.text).flatMap { values(it.declaredValue) }

    private fun returnValues(callee: PsiExpr?): List<PsiExpr> =
        values(callee).filterIsInstance<PsiClosure>().flatMap { values(it.body) }

    private val PsiElement.declaredValue: PsiExpr?
        get() = when (val owner = parent) {
            is PsiLetBinding -> owner.initializer
            is PsiClosure -> owner
            is PsiNamed -> when (owner.parent) {
                is PsiDict -> owner.expression
                is PsiDestructuring -> owner.name
                else -> null
            }
            is PsiKeyed -> owner.expression
            else -> null
        }
}

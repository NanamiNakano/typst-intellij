package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

/** A node that can be used as a pattern. Identifiers can also be references. */
interface PsiPattern : PsiElement

val PsiLetBinding.pattern: PsiPattern? get() = after(Kind.LET) as? PsiPattern

/** The named function in `let f(x) = x`. In `let f = x => x`, only [initializer] is a closure. */
val PsiLetBinding.closure: PsiClosure? get() = after(Kind.LET) as? PsiClosure
val PsiLetBinding.initializer: PsiExpr? get() = closure ?: after(Kind.EQ) as? PsiExpr
val PsiLetBinding.bindings: List<PsiIdent> get() = buildList { collectBindings(pattern ?: closure?.name) }

val PsiForLoop.pattern: PsiPattern? get() = after(Kind.FOR) as? PsiPattern
val PsiForLoop.bindings: List<PsiIdent> get() = buildList { collectBindings(pattern) }

val PsiClosure.name: PsiIdent? get() = firstChild as? PsiIdent
val PsiClosure.body: PsiExpr? get() = lastChild as? PsiExpr

val PsiParams.items: Sequence<PsiElement>
    get() = childElements.filter { it is PsiPattern || it is PsiNamed || it is PsiSpread }
val PsiParams.bindings: List<PsiIdent> get() = buildList { items.forEach { collectBindings(it) } }

val PsiNamed.pattern: PsiPattern?
    get() = if (parent is PsiDestructuring) after(Kind.COLON) as? PsiPattern else null

// Reassignment can also target a field or a call such as array.at(0).
val PsiDestructuring.items: Sequence<PsiElement>
    get() = childElements.filter { it is PsiPattern || it is PsiExpr || it is PsiNamed || it is PsiSpread }

val PsiNamed.destructuringSource: PsiExpr?
    get() {
        val pattern = parent as? PsiDestructuring ?: return null
        return when (val owner = pattern.parent) {
            is PsiLetBinding -> owner.initializer
            is PsiDestructAssignment -> owner.value
            is PsiNamed -> owner.name
            else -> null
        }
    }

val PsiDestructAssignment.pattern: PsiPattern? get() = firstChild as? PsiPattern
val PsiDestructAssignment.value: PsiExpr? get() = after(Kind.EQ) as? PsiExpr

private fun MutableList<PsiIdent>.collectBindings(item: PsiElement?) {
    when (item) {
        is PsiIdent -> add(item)
        is PsiParenthesized -> collectBindings(item.after(Kind.LEFT_PAREN) as? PsiPattern)
        is PsiDestructuring -> item.items.forEach { collectBindings(it) }
        is PsiSpread -> (item.expr as? PsiIdent)?.let(::add)
        // Named parameters bind the name before ':', renamed patterns the one after it.
        is PsiNamed -> collectBindings(if (item.parent is PsiParams) item.name else item.pattern)
    }
}

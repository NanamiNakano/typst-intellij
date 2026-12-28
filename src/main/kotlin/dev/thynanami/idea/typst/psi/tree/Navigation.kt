package dev.thynanami.idea.typst.psi.tree

import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.TokenType
import dev.thynanami.idea.typst.psi.SyntaxTokenType
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

/** Significant leaves skip trivia, empty composites and rejected syntax inside error elements. */
val PsiElement.leftmostLeaf: PsiElement? get() = node.significantLeaf(forward = true, within = true)
val PsiElement.rightmostLeaf: PsiElement? get() = node.significantLeaf(forward = false, within = true)
val PsiElement.prevLeaf: PsiElement? get() = node.significantLeaf(forward = false, within = false)
val PsiElement.nextLeaf: PsiElement? get() = node.significantLeaf(forward = true, within = false)

private fun ASTNode.significantLeaf(forward: Boolean, within: Boolean): PsiElement? {
    // findElementAt can return a token inside an error. Leave the whole rejected expression at once.
    val error = generateSequence(treeParent) { it.treeParent }.lastOrNull { it.elementType == TokenType.ERROR_ELEMENT }
    if (within && error != null) return null
    val boundary = if (within) this else null
    var current = if (within) this else (error ?: this).adjacentSubtree(forward, boundary)
    while (current != null) {
        val kind = current.elementType
        if (kind is SyntaxTokenType && kind != Kind.ERROR && !TRIVIA.contains(kind)) return current.psi
        val child = when {
            kind == TokenType.ERROR_ELEMENT -> null
            forward -> current.firstChildNode
            else -> current.lastChildNode
        }
        current = child ?: current.adjacentSubtree(forward, boundary)
    }
    return null
}

private fun ASTNode.adjacentSubtree(forward: Boolean, boundary: ASTNode?): ASTNode? {
    var current = this
    while (current !== boundary) {
        val sibling = if (forward) current.treeNext else current.treePrev
        if (sibling != null) return sibling
        current = current.treeParent ?: break
    }
    return null
}

enum class Side { Before, After }

/** Leaf at an absolute UTF-16 cursor position, including trivia and error elements. */
fun PsiElement.leafAt(offset: Int, side: Side): PsiElement? {
    val range = textRange
    if (offset !in range.startOffset..range.endOffset || side == Side.After && offset == range.endOffset) return null
    return node.descend(
        matches = { node, _ -> node.elementType == TokenType.ERROR_ELEMENT || node.firstChildNode == null },
        covers = { child, start, end ->
            when (side) {
                // Typst also accepts the last child at its start, including in an empty tree.
                Side.Before -> start < offset && offset <= end || start == offset && child.treeNext == null
                Side.After -> start <= offset && offset < end
            }
        },
    )
}

/** Outermost node in this subtree with exactly the given absolute UTF-16 range. */
fun PsiElement.findRange(range: TextRange): PsiElement? = node.descend(
    matches = { node, start -> start == range.startOffset && node.textLength == range.length },
    covers = { _, start, end -> start <= range.startOffset && range.endOffset <= end },
)

// Accumulate offsets while scanning siblings, avoiding a textRange lookup on each child.
private inline fun ASTNode.descend(
    matches: (node: ASTNode, start: Int) -> Boolean,
    covers: (child: ASTNode, start: Int, end: Int) -> Boolean,
): PsiElement? {
    var current = this
    var start = startOffset
    while (!matches(current, start)) {
        if (current.elementType == TokenType.ERROR_ELEMENT) return null
        var child = current.firstChildNode ?: return null
        while (!covers(child, start, start + child.textLength)) {
            start += child.textLength
            child = child.treeNext ?: return null
        }
        current = child
    }
    return current.psi
}

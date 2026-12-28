package dev.thynanami.idea.typst.psi

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiErrorElement
import dev.thynanami.idea.typst.ParsingTestCase
import dev.thynanami.idea.typst.psi.tree.*

class NavigationTest : ParsingTestCase() {
    private fun markup(source: String) = parse("navigation", source).markup

    fun testLinkedNode() {
        val root = markup("#set text(12pt, red)")
        val text = checkNotNull(root.leafAt(7, Side.Before))
        assertSame(text, root.leafAt(7, Side.After))
        assertEquals("text", text.text)
        assertEquals(5, text.textOffset)
        assertEquals(2, text.indexInParent)
        assertEquals(" ", text.prevSibling?.text)
        val set = checkNotNull(text.prevSignificantSibling)
        assertEquals("set", set.text)
        assertSame(text, set.nextSignificantSibling)
        assertNull(set.prevSignificantSibling)
        assertSame(root.firstChild, set.prevLeaf)
        assertEquals("(", text.nextLeaf?.text)
    }

    fun testLeavesAcrossSubtreesAndTrivia() {
        val root = markup("a /* skip */\n\n*b* // tail")
        val a = root.firstChild
        val strong = root.expressions.last() as PsiStrong
        assertSame(strong, a.nextSignificantSibling)
        assertSame(a, strong.prevSignificantSibling)
        assertSame(strong.firstChild, a.nextLeaf)
        assertSame(a, strong.firstChild.prevLeaf)
        assertSame(a, root.leftmostLeaf)
        assertSame(strong.lastChild, root.rightmostLeaf)
        assertNull(a.prevLeaf)
        assertNull(strong.lastChild.nextLeaf)
        assertNull(markup(" // comment").leftmostLeaf)
    }

    fun testAbsoluteUtf16OffsetsAndCursorSides() {
        val source = "🍁 #let x = 10"
        val binding = markup(source).expressions.last() as PsiLetBinding
        val offset = source.indexOf("10")
        val space = checkNotNull(binding.leafAt(offset, Side.Before))
        val number = checkNotNull(binding.leafAt(offset, Side.After))
        assertEquals(" ", space.text)
        assertEquals("10", number.text)
        assertEquals("=", space.prevLeaf?.text)
        assertSame(space.prevLeaf, number.prevLeaf)
        assertSame(number, space.nextLeaf)
        assertSame(number, binding.leafAt(source.length, Side.Before))
        assertNull(binding.leafAt(source.length, Side.After))
        assertNull(binding.leafAt(0, Side.After))
    }

    fun testBeforeAtStartAndEmptyNodes() {
        val empty = markup("")
        assertSame(empty, empty.leafAt(0, Side.Before))
        assertNull(empty.leafAt(0, Side.After))
        assertNull(empty.leftmostLeaf)
        assertNull(empty.rightmostLeaf)
        val single = markup("word")
        assertSame(single.firstChild, single.leafAt(0, Side.Before))
        assertNull(markup("one~two").leafAt(0, Side.Before))

        val missing = markup("#")
        assertTrue(missing.lastChild is PsiErrorElement)
        assertSame(missing.firstChild, missing.leafAt(1, Side.Before))
        assertNull(missing.leafAt(1, Side.After))
        assertNull(missing.firstChild.nextLeaf)
    }

    fun testExactRangePrefersOutermostMatch() {
        val root = markup("= Head <label>")
        val heading = root.firstChild as PsiHeading
        assertSame(root, root.findRange(root.textRange))
        assertSame(heading.body, root.findRange(TextRange(2, 6)))
        assertNull(root.findRange(TextRange(2, 5)))
        assertNull(root.findRange(TextRange(3, 8)))
        assertNull(heading.findRange(root.lastChild.textRange))
    }

    fun testErrorsAreAddressableButSkippedInLeafTraversal() {
        val root = markup("] x ]")
        assertTrue(root.firstChild is PsiErrorElement)
        assertSame(root.firstChild, root.leafAt(0, Side.After))
        assertSame(root.lastChild, root.leafAt(root.textLength, Side.Before))
        val x = root.expressions.single()
        assertSame(x, root.leftmostLeaf)
        assertSame(x, root.rightmostLeaf)
        assertNull(x.prevLeaf)
        assertNull(x.nextLeaf)
    }

    fun testTraversalFromInsideRejectedSyntax() {
        val root = markup("#import \"a\": ```lang```\nnext")
        val token = checkNotNull(root.containingFile.findElementAt(16))
        assertEquals("lang", token.text)
        assertTrue(root.leafAt(16, Side.After) is PsiErrorElement)
        assertNull(token.leftmostLeaf)
        assertNull(token.rightmostLeaf)
        assertEquals(":", token.prevLeaf?.text)
        assertEquals("next", token.nextLeaf?.text)
    }
}

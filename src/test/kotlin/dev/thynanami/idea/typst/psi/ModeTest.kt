package dev.thynanami.idea.typst.psi

import dev.thynanami.idea.typst.ParsingTestCase
import dev.thynanami.idea.typst.psi.tree.SyntaxMode
import dev.thynanami.idea.typst.psi.tree.SyntaxMode.Code
import dev.thynanami.idea.typst.psi.tree.SyntaxMode.Markup
import dev.thynanami.idea.typst.psi.tree.SyntaxMode.Math
import dev.thynanami.idea.typst.psi.tree.markup
import dev.thynanami.idea.typst.psi.tree.modeAfter
import dev.thynanami.idea.typst.psi.tree.parentMode

class ModeTest : ParsingTestCase() {
    // Cursor cases from typst-syntax's kind.rs.
    private fun checkMode(source: String, expected: SyntaxMode?, vararg offsets: Int) {
        val file = parse("mode", source)
        for (offset in offsets) {
            val leaf = checkNotNull(file.findElementAt(offset))
            assertEquals("$source at $offset", expected, leaf.modeAfter)
        }
    }

    fun testTriviaAndRawText() {
        checkMode("#! typ\n", null, 0, 3)
        checkMode("#! typ\n", Markup, 6)
        checkMode("/* x */ // y", null, 0, 4, 9)
        checkMode("```l r\n```", null, 0, 3, 4, 5, 6)
        checkMode("```l r\n```", Markup, 7)
        checkMode("#`r`", null, 1, 2)
        checkMode("#`r`", Code, 3)
    }

    fun testErrorsInheritMode() {
        checkMode("*/", Markup, 0)
        checkMode("#{*/}", Code, 2)
        checkMode("$*/$", Math, 1)
        checkMode("#import \"a\": ```lang```", Code, 13, 16, 20)
    }

    fun testEmbeddedExpressions() {
        checkMode("<l>", Markup, 1)
        checkMode("#<l>", Code, 2)
        checkMode("#let x;", Markup, 6)
        checkMode("@label[x @y]", Markup, 6, 11)
        checkMode("$#[x]$", Code, 1, 4)
        checkMode("$#[x]$", Markup, 2, 3)
        checkMode($$"$ff(..args, named: key)$", Math, 4, 6, 16, 17)
        checkMode("$#f(x, ..args, named: key)$", Code, 3, 4, 5, 7, 9, 19, 20)
    }

    fun testEquationBoundaries() {
        checkMode($$"$ #$x$; $", Math, 0, 1, 3, 4, 6, 7)
        checkMode($$"$ #$x$; $", Code, 2, 5)
        checkMode($$"$ #$x$; $", Markup, 8)
        val root = parse("mode", "$$").markup
        assertNull(root.parentMode)
        assertEquals(Markup, root.modeAfter)
        val opener = root.firstChild.firstChild
        assertEquals(Markup, opener.parentMode)
        assertEquals(Math, opener.modeAfter)
    }
}

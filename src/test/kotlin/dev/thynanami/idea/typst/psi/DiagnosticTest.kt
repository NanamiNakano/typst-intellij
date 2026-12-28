package dev.thynanami.idea.typst.psi

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.util.TextRange
import dev.thynanami.idea.typst.EditorTestCase
import dev.thynanami.idea.typst.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.tree.markup

class DiagnosticTest : ParsingTestCase() {
    fun testDiagnostics() = Suite.compare("typst-diagnostics") { name, source ->
        val file = parse(name, source)
        val diagnosis = file.diagnosis
        val (errors, warnings) = file.errorsAndWarnings()
        assertEquals(name, Diagnosis(errors.isNotEmpty(), warnings.isNotEmpty()), diagnosis)
        buildString {
            for (diagnostic in errors) appendDiagnostic(diagnostic)
            for (diagnostic in warnings) appendDiagnostic(diagnostic)
        }
    }

    fun testSubtreeDiagnostics() {
        val root = parse("diagnostics", "** plain #let x =").markup
        val strong = root.firstChild
        val binding = root.lastChild
        assertNull(root.syntaxDiagnostic)
        assertTrue(root.diagnosis.both)
        assertEquals(Diagnosis(warnings = true), strong.diagnosis)
        assertEquals(Diagnosis(errors = true), binding.diagnosis)
        assertEquals(root.diagnosis, strong.diagnosis or binding.diagnosis)
        assertFalse(binding.firstChild.diagnosis.either)

        val (errors, warnings) = root.errorsAndWarnings()
        assertEquals(strong.syntaxDiagnostic, warnings.single())
        assertEquals(binding.lastChild.syntaxDiagnostic, errors.single())
        assertEquals("expected expression", errors.single().message)
        assertEquals(TextRange.from(root.textLength, 0), errors.single().range)
        assertEquals(binding.errorsAndWarnings(), binding.lastChild.errorsAndWarnings())
    }

    fun testHintSeparatorInDictionaryKey() {
        val file = parse("key", """#("a\nHint: b": 1, "a\nHint: b": 2)""")
        val error = file.errorsAndWarnings().first.single()
        assertEquals("duplicate key: a\nHint: b", error.message)
        assertTrue(error.hints.isEmpty())
    }

    private fun StringBuilder.appendDiagnostic(diagnostic: SyntaxDiagnostic) {
        val range = diagnostic.range
        val severity = if (diagnostic.isError) "error" else "warning"
        append("\t$severity ${range.startOffset}..${range.endOffset} ${escape(diagnostic.message)}")
        for (hint in diagnostic.hints) {
            append("\thint")
            hint.range?.let { append("@${it.startOffset}..${it.endOffset}") }
            append(" ${escape(hint.message)}")
        }
    }

    private fun escape(text: String) = text.replace("\\", "\\\\")
        .replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n")
}

class DiagnosticEditTest : EditorTestCase() {
    fun testErrors() {
        configure("#let x =")
        assertEquals("Expected expression", myFixture.doHighlighting(HighlightSeverity.ERROR).single().description)
        configure("#\"unfinished")
        assertEquals(1, myFixture.doHighlighting(HighlightSeverity.ERROR).size)
    }

    fun testRejectedExpressionRange() {
        configure("#let x = (1, key: 2 * 3)")
        assertEquals("key: 2 * 3", myFixture.doHighlighting(HighlightSeverity.ERROR).single().text)
    }

    fun testSyntaxWarnings() {
        val stars = "No text within stars\nHint: using multiple consecutive stars (e.g. **) has no additional effect"
        configure(
            """🌏 <warning descr="$stars">**</warning> <warning>__</warning> ```<warning>C++</warning> code```"""
        )
        myFixture.checkHighlighting()
    }

    fun testDiagnosticTooltips() {
        configure("#set ()")
        val missing = myFixture.doHighlighting(HighlightSeverity.ERROR).single()
        assertEquals(4, missing.startOffset)
        assertEquals("Expected identifier\nHint: there may not be any spaces before the argument list", missing.description)
        assertTrue(checkNotNull(missing.toolTip).contains("<br/><b>Hint:</b>"))

        configure("#{ a && b }")
        val operator = myFixture.doHighlighting(HighlightSeverity.ERROR).single()
        val tooltip = checkNotNull(operator.toolTip)
        assertTrue(tooltip, "<code>&amp;&amp;</code>" in tooltip)
        assertTrue(tooltip, "<code>and</code>" in tooltip)

        configure("""🌏 ```C++ code```""")
        val warning = myFixture.doHighlighting(HighlightSeverity.WARNING).single()
        assertEquals("C++", warning.text)
        assertEquals(4, checkNotNull(warning.toolTip).split("<b>Hint:</b>").size - 1)
    }

    fun testUnclosedDelimiterEdit() {
        configure("""
            📝 #f<error descr="Unclosed delimiter">(</error>1<caret>;
            = Next
        """.trimIndent())
        myFixture.checkHighlighting()
        myFixture.type(")")
        assertEmpty(myFixture.doHighlighting(HighlightSeverity.ERROR))
    }

    fun testRawHintRangesAfterEdits() {
        val file = configure("🚀```C++🌍 test```")
        fun checkRanges(start: Int) {
            val raw = file.markup.lastChild as PsiRaw
            val warning = checkNotNull(raw.syntaxDiagnostic)
            val tag = TextRange.from(start, 1)
            assertEquals(TextRange.from(start, "C++🌍".length), warning.range)
            assertEquals(listOf(null, null, tag, tag), warning.hints.map { it.range })
            assertEquals(warning, raw.errorsAndWarnings().second.single())
            assertEquals(warning, file.errorsAndWarnings().second.single())
        }

        checkRanges(5)
        typeAt(0, "Hi ")
        checkRanges(8)
        typeAt(9, " ")
        assertNull(file.markup.lastChild.syntaxDiagnostic)
        assertFalse(file.diagnosis.either)
    }

    fun testDiagnosticsAfterEdits() {
        val file = configure("** #")
        assertTrue(file.diagnosis.both)
        assertEquals(TextRange(0, 2), file.errorsAndWarnings().second.single().range)

        typeAt(0, "Hi ")
        val (errors, warnings) = file.errorsAndWarnings()
        assertEquals(TextRange(3, 5), warnings.single().range)
        assertEquals(TextRange(7, 7), errors.single().range)

        typeAt(4, "x")
        assertEquals(Diagnosis(errors = true), file.diagnosis)
        typeAt(file.textLength, "1")
        assertFalse(file.diagnosis.either)
    }
}

package dev.thynanami.idea.typst.highlighting

import com.intellij.application.options.colors.highlighting.HighlightData
import com.intellij.application.options.colors.highlighting.HighlightsExtractor
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.options.colors.ColorSettingsPages
import com.intellij.openapi.util.TextRange
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.thynanami.idea.typst.Suite
import java.awt.Font

class HighlightingTest : BasePlatformTestCase() {
    override fun getTestDataPath() = Suite.path

    fun testTags() {
        val tags = checkNotNull(javaClass.getResourceAsStream("/typst-highlights/tags.txt")).bufferedReader().readLines()
        assertEquals(tags, Tag.entries.map { it.name })
    }

    fun testMarkup() {
        myFixture.configureByText("notes.typ", """
            = *A _nested_ heading* <intro>
            See @intro, [plain text]: `raw` and https://typst.app
            - item
            / Term: definition
        """.trimIndent())
        val tags = highlights()
        assertEquals(listOf("= *A _nested_ heading*"), tags[Tag.Heading.key])
        assertEquals(listOf("*A _nested_ heading*"), tags[Tag.Strong.key])
        assertEquals(listOf("_nested_"), tags[Tag.Emph.key])
        assertEquals(listOf("<intro>"), tags[Tag.Label.key])
        assertEquals(listOf("@intro"), tags[Tag.Ref.key])
        assertEquals(listOf("`raw`"), tags[Tag.Raw.key])
        assertEquals(listOf("https://typst.app"), tags[Tag.Link.key])
        assertEquals(listOf("-", "/"), tags[Tag.ListMarker.key])
        assertEquals(listOf("Term"), tags[Tag.ListTerm.key])
        assertEquals(listOf(":"), tags[Tag.Punctuation.key])
        assertNull(tags[Tag.Operator.key])
    }

    fun testCodeAndMath() {
        myFixture.configureByText("notes.typ", $$"""
            // Units
            #let scale(x) = x * 2 / 3
            #show heading: emph
            #obj.render[Hi]~#unit
            $ (x_1 + alpha)/sqrt(2) $
        """.trimIndent())
        val tags = highlights()
        assertEquals(listOf("// Units"), tags[Tag.Comment.key])
        assertEquals(listOf("#", "let", "#", "show"), tags[Tag.Keyword.key])
        assertEquals(listOf("scale", "heading", "emph", "render", "sqrt"), tags[Tag.Function.key])
        assertEquals(listOf("#", "obj", "#", "unit", "alpha"), tags[Tag.Interpolated.key])
        assertEquals(listOf("=", "*", "/"), tags[Tag.Operator.key])
        assertEquals(listOf("2", "3"), tags[Tag.Number.key])
        assertEquals(listOf("~"), tags[Tag.Escape.key])
        assertEquals(listOf("$", "$"), tags[Tag.MathDelimiter.key])
        assertEquals(listOf("_", "/"), tags[Tag.MathOperator.key])
        assertEquals(listOf("(", ")"), tags[Tag.MathGroupingParens.key])
    }

    fun testHashHighlighting() {
        val text = """
            #import "lib.typ"
            #let n = 1
            #true #42 #1.5 #2pt #"text" #name #call() #text[Hi] #obj.method()
            #(n) #{n} #[Hi]
        """.trimIndent()
        myFixture.configureByText("notes.typ", text)
        for (offset in text.indices) {
            if (text[offset] in "(){}[]") assertEquals(Tag.Punctuation.key, lexicalKey(offset))
            if (text[offset] != '#') continue
            val token = myFixture.editor.highlighter.createIterator(offset)
            assertEquals(offset, token.start)
            assertEquals(offset + 1, token.end)
            val hashKey = token.textAttributesKeys.single()
            token.advance()
            assertEquals(hashKey, token.textAttributesKeys.single())
        }
    }

    fun testIdentifierHighlighting() {
        val text = $$"""
            #let scale(x) = calc.abs(x)
            #name #call() #text[Hi] #obj.method().value #spaced (x) #note/* gap */(x)
            $ alpha sqrt(x) arrow.right limits(x) $
        """.trimIndent()
        myFixture.configureByText("notes.typ", text)
        for (name in listOf("scale", "abs", "call", "text", "method", "sqrt", "limits")) {
            assertEquals(name, Tag.Function.key, lexicalKey(text.indexOf(name)))
        }
        for (name in listOf("name", "obj", "value", "spaced", "note", "alpha", "arrow", "right")) {
            assertEquals(name, Tag.Interpolated.key, lexicalKey(text.indexOf(name)))
        }
        assertNull(lexicalKey(text.indexOf("calc")))
    }

    fun testHashEdit() {
        myFixture.configureByText("notes.typ", "#impor<caret>")
        assertEquals(Tag.Interpolated.key, lexicalKey(0))
        myFixture.type("t")
        assertEquals(Tag.Keyword.key, lexicalKey(0))
        myFixture.type("s")
        assertEquals(Tag.Interpolated.key, lexicalKey(0))
    }

    fun testEdit() {
        myFixture.configureByText("notes.typ", "#greet<caret>")
        assertEquals(listOf("#", "greet"), highlights()[Tag.Interpolated.key])
        myFixture.type("()")
        assertEquals(Tag.Function.key, lexicalKey(0))
        assertEquals(Tag.Function.key, lexicalKey(1))
        val tags = highlights()
        assertNull(tags[Tag.Interpolated.key])
        assertEquals(listOf("#", "greet"), tags[Tag.Function.key])

        myFixture.editor.caretModel.moveToOffset("#greet".length)
        myFixture.type(" ")
        assertEquals(Tag.Interpolated.key, lexicalKey(0))
        assertEquals(Tag.Interpolated.key, lexicalKey(1))
    }

    fun testErrors() {
        myFixture.configureByText("notes.typ", "#let x =")
        assertEquals("Expected expression", myFixture.doHighlighting(HighlightSeverity.ERROR).single().description)
        myFixture.configureByText("notes.typ", "#\"unfinished")
        assertEquals(1, myFixture.doHighlighting(HighlightSeverity.ERROR).size)
        assertEquals(listOf(Tag.Error.key), myFixture.editor.highlighter.createIterator(1).textAttributesKeys.toList())
    }

    fun testUnclosedDelimiterEdit() {
        myFixture.configureByText("notes.typ", """
            📝 #f<error descr="Unclosed delimiter">(</error>1<caret>;
            = Next
        """.trimIndent())
        myFixture.checkHighlighting()
        val heading = myFixture.doHighlighting().single { it.forcedTextAttributesKey == Tag.Heading.key }
        assertEquals("= Next", heading.text)

        myFixture.type(")")
        assertEmpty(myFixture.doHighlighting(HighlightSeverity.ERROR))
    }

    fun testSyntaxWarnings() {
        val stars = "No text within stars\nHint: using multiple consecutive stars (e.g. **) has no additional effect"
        myFixture.configureByText(
            "notes.typ",
            """🌏 <warning descr="$stars">**</warning> <warning>__</warning> ```<warning>C++</warning> code```"""
        )
        myFixture.checkHighlighting()
    }

    fun testColorSettings() {
        val page = ColorSettingsPages.getInstance().registeredPages.filterIsInstance<TypstColorSettingsPage>().single()
        assertEquals(Tag.entries.map { it.key }, page.attributeDescriptors.map { it.key })
        val scheme = EditorColorsManager.getInstance().globalScheme
        assertEquals(Font.BOLD, scheme.getAttributes(Tag.Strong.key).fontType)
        assertEquals(Font.ITALIC, scheme.getAttributes(Tag.Emph.key).fontType)

        val extra = mutableListOf<HighlightData>()
        val demo = HighlightsExtractor(page.additionalHighlightingTagToDescriptorMap).extractHighlights(page.demoText, extra)
        val shown = extra.map { it.highlightKey }.toMutableSet()
        val highlighter = page.highlighter
        val lexer = highlighter.highlightingLexer
        lexer.start(demo)
        while (lexer.tokenType != null) {
            shown.addAll(highlighter.getTokenHighlights(lexer.tokenType!!))
            lexer.advance()
        }
        assertEquals(Tag.entries.map { it.key }.toSet(), shown)
    }

    private fun lexicalKey(offset: Int) = myFixture.editor.highlighter.createIterator(offset).textAttributesKeys.singleOrNull()

    private fun highlights(): Map<TextAttributesKey, List<String>> {
        val editor = myFixture.editor
        val infos = myFixture.doHighlighting()
        assertEmpty(infos.filter { it.severity == HighlightSeverity.ERROR })
        val ranges = mutableListOf<Pair<TextRange, TextAttributesKey>>()
        val tokens = editor.highlighter.createIterator(0)
        while (!tokens.atEnd()) {
            for (key in tokens.textAttributesKeys) {
                ranges.add(TextRange(tokens.start, tokens.end) to key)
            }
            tokens.advance()
        }
        for (info in infos) {
            val key = info.forcedTextAttributesKey ?: continue
            ranges.add(TextRange(info.startOffset, info.endOffset) to key)
        }
        val text = editor.document.text
        return ranges.sortedBy { it.first.startOffset }.groupBy({ it.second }, { it.first.substring(text) })
    }
}

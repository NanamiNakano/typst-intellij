package dev.thynanami.idea.typst.highlighting

import com.intellij.lang.ASTNode
import com.intellij.lexer.Lexer
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
internal class HighlightingFixtureTest(private val directory: String) : ParsingTestCase("", "typ", TypstParserDefinition()) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun directories() = Suite.directories
    }

    override fun getTestDataPath() = Suite.path

    @Test
    fun highlight() {
        val lexer = TypstSyntaxHighlighter().highlightingLexer
        for (file in Suite.files(directory)) {
            val cases = Suite.cases(file)
            val highlights = checkNotNull(javaClass.getResourceAsStream("/typst-highlights/$file.txt"))
                .bufferedReader().readLines()
            assertEquals(file, cases.size, highlights.size)
            for ((index, case) in cases.withIndex()) {
                val (name, source) = case
                if (highlights[index] == "$name Skip") continue
                val psi = parseFile(name, source)
                lexer.start(source)
                val actual = buildString {
                    append(name)
                    appendHighlights(psi.firstChild.node, lexer)
                }
                assertNull("$file $name", lexer.tokenType)
                assertEquals("$file $name", highlights[index], actual)
            }
        }
    }

    private fun StringBuilder.appendHighlights(node: ASTNode, lexer: Lexer) {
        if (node.textLength == 0) return
        if (node.firstChildNode == null) {
            tokenTag(checkNotNull(lexer.tokenType))?.let {
                append(" ${lexer.tokenStart}..${lexer.tokenEnd}=$it")
            }
            lexer.advance()
        } else {
            for (child in node.getChildren(null)) appendHighlights(child, lexer)
        }
        contextualTag(node.psi)?.let {
            append(" ${node.startOffset}..${node.textRange.endOffset}=$it")
        }
    }
}

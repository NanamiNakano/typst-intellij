package dev.thynanami.idea.typst.highlighting

import com.intellij.psi.PsiFile
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition

class HighlightingFixtureTest : ParsingTestCase("", "typ", TypstParserDefinition()) {
    override fun getTestDataPath() = Suite.path

    private val lexer = TypstSyntaxHighlighter().highlightingLexer

    fun testHighlights() = Suite.compare("typst-highlights") { name, source ->
        val psi = parseFile(name, source)
        if (PsiTreeUtil.hasErrorElements(psi)) " Skip" else highlights(psi)
    }

    private fun highlights(psi: PsiFile) = buildString {
        lexer.start(psi.text)
        for (node in SyntaxTraverser.astTraverser(psi.firstChild.node).postOrderDfsTraversal()) {
            if (node.textLength == 0) continue
            if (node.firstChildNode == null) {
                tokenTag(checkNotNull(lexer.tokenType))?.let {
                    append(" ${lexer.tokenStart}..${lexer.tokenEnd}=$it")
                }
                lexer.advance()
            }
            contextualTag(node.psi)?.let {
                append(" ${node.startOffset}..${node.textRange.endOffset}=$it")
            }
        }
        assertNull(psi.name, lexer.tokenType)
    }
}

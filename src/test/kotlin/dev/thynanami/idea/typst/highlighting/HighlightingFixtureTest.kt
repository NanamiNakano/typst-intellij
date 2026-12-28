package dev.thynanami.idea.typst.highlighting

import com.intellij.psi.PsiFile
import com.intellij.psi.SyntaxTraverser
import dev.thynanami.idea.typst.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.diagnosis

class HighlightingFixtureTest : ParsingTestCase() {
    private val lexer = TypstSyntaxHighlighter().highlightingLexer

    fun testHighlights() = Suite.compare("typst-highlights") { name, source ->
        val psi = parse(name, source)
        if (psi.diagnosis.errors) " Skip" else highlights(psi)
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

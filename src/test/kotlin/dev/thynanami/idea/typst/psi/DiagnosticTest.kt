package dev.thynanami.idea.typst.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.TokenType
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition

class DiagnosticTest : ParsingTestCase("", "typ", TypstParserDefinition()) {
    override fun getTestDataPath() = Suite.path

    fun testDiagnostics() = Suite.compare("typst-diagnostics") { name, source ->
        diagnostics(parseFile(name, source).node)
    }

    // typst-syntax lists errors first, then warnings, each in tree order.
    private fun diagnostics(root: ASTNode) = buildString {
        val warnings = StringBuilder()
        val nodes = SyntaxTraverser.astTraverser(root).expandTypes { it != TokenType.ERROR_ELEMENT }
        for (node in nodes) {
            if (node.elementType == TokenType.ERROR_ELEMENT) {
                val description = (node.psi as PsiErrorElement).errorDescription
                val parts = description.replaceFirstChar { it.lowercaseChar() }.split("\nHint: ")
                append("\terror ${node.startOffset}..${node.textRange.endOffset} ${escape(parts.first())}")
                for (hint in parts.drop(1)) append("\thint ${escape(hint)}")
            } else {
                syntaxWarning(node)?.let { warnings.appendWarning(it) }
            }
        }
        append(warnings)
    }

    private fun StringBuilder.appendWarning(warning: SyntaxWarning) {
        val range = warning.range
        append("\twarning ${range.startOffset}..${range.endOffset} ${escape(warning.message)}")
        for (hint in warning.hints) {
            append("\thint")
            hint.range?.let { append("@${it.startOffset}..${it.endOffset}") }
            append(" ${escape(hint.message)}")
        }
    }

    private fun escape(text: String) = text.replace("\\", "\\\\")
        .replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n")
}

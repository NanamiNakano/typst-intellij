package dev.thynanami.idea.typst.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.TokenType
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition

class ParsingTest : ParsingTestCase("", "typ", TypstParserDefinition()) {
    override fun getTestDataPath() = Suite.path

    fun testTrees() = Suite.compare("typst-trees") { name, source ->
        " " + tree(parseFile(name, source).firstChild.node)
    }

    // The platform omits zero-width leaves such as raw trimming boundaries.
    private fun tree(node: ASTNode): String {
        if (node.elementType == TokenType.ERROR_ELEMENT) return "Error:${node.textLength}"
        val kind = node.elementType.toString()
        if (node.firstChildNode == null) return "$kind:${node.textLength}"
        return node.getChildren(null).filter { it.textLength > 0 }
            .joinToString(" ", "$kind(", ")", transform = ::tree)
    }
}

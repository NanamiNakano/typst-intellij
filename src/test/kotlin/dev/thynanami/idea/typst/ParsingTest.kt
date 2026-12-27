package dev.thynanami.idea.typst

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
internal class ParsingTest(private val directory: String) : ParsingTestCase("", "typ", TypstParserDefinition()) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun directories() = Suite.directories
    }

    override fun getTestDataPath() = Suite.path

    @Test
    fun parse() {
        for ((file, name, source, expected) in Suite.cases(directory)) {
            val psi = parseFile(name, source)
            val error = PsiTreeUtil.findChildOfType(psi, PsiErrorElement::class.java)
            val tree = if (error == null) describe(psi.firstChild.node) else "Error"
            assertEquals("$file $name", expected, "$name $tree")
        }
    }

    // The platform omits zero-width leaves such as raw trimming boundaries.
    private fun describe(node: ASTNode): String {
        val kind = node.elementType.toString()
        if (node.firstChildNode == null) return "$kind:${node.textLength}"
        return node.getChildren(null).filter { it.textLength > 0 }
            .joinToString(" ", "$kind(", ")", transform = ::describe)
    }
}

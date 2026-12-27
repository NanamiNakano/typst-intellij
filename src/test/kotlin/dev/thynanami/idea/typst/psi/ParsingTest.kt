package dev.thynanami.idea.typst.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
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
        for (file in Suite.files(directory)) {
            val cases = Suite.cases(file)
            val trees = checkNotNull(javaClass.getResourceAsStream("/typst-trees/$file.txt")).bufferedReader().readLines()
            assertEquals(file, cases.size, trees.size)
            for ((index, case) in cases.withIndex()) {
                val psi = parseFile(case.name, case.source)
                val error = PsiTreeUtil.findChildOfType(psi, PsiErrorElement::class.java)
                val tree = if (error == null) describe(psi.firstChild.node) else "Error"
                assertEquals("$file ${case.name}", trees[index], "${case.name} $tree")
            }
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

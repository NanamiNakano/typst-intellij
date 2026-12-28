package dev.thynanami.idea.typst.psi

import com.intellij.testFramework.ParsingTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition
import dev.thynanami.idea.typst.psi.tree.*

class TreeTest : ParsingTestCase("", "typ", TypstParserDefinition()) {
    override fun getTestDataPath() = Suite.path

    private fun expression(source: String) = (parseFile("tree", source) as TypstFile).markup.expressions.single()

    fun testNestedBindings() {
        val binding = expression("#let f((x, _, key: y), z: fallback, ..rest) = x") as PsiLetBinding
        assertEquals("f", binding.bindings.single().text)
        val parameters = checkNotNull(binding.closure).params
        assertEquals(listOf("x", "y", "z", "rest"), parameters.bindings.map { it.text })

        val loop = expression("#for (i, value) in xs [#value]") as PsiForLoop
        assertEquals(listOf("i", "value"), loop.bindings.map { it.text })

        val call = expression("#f(width: x)") as PsiFuncCall
        val argument = call.args.items.single() as PsiNamed
        assertNull(argument.pattern)
        assertEquals("x", argument.expression?.text)
    }

    fun testImportNames() {
        fun module(source: String) = expression("#import $source") as PsiModuleImport
        val file = module("\"dir/lib.typ\"")
        assertEquals("lib", file.boundName)
        assertNull(file.boundIdentifier)
        assertEquals("test-pkg", module("\"@preview/test-pkg:1.2.3\"").boundName)
        assertNull(module("get-path()").boundName)
        val aliased = module("get-path() as lib: *")
        assertEquals("lib", aliased.boundName)
        assertSame(aliased.alias, aliased.boundIdentifier)

        val selective = module("\"lib.typ\": a.b as c, d")
        assertNull(selective.boundName)
        val (renamed, plain) = selective.items.toList()
        assertEquals("c", renamed.boundName)
        assertSame(renamed.alias, renamed.boundIdentifier)
        assertEquals("d", plain.boundName)
        assertSame(plain.originalName, plain.boundIdentifier)
    }

    fun testDepthRecovery() {
        val count = MAX_DEPTH + 10
        val source = "#{" + "(".repeat(count) + "1" + ")".repeat(count) + "}\n= Next"
        val file = parseFile("nested", source) as TypstFile
        val expressions = file.markup.expressions.toList()
        assertTrue(expressions.first() is PsiCodeBlock)
        assertEquals("= Next", expressions.last().text)
    }

    fun testMissingOperands() {
        val code = expression("#{x +}") as PsiCodeBlock
        val binary = code.body.expressions.single() as PsiBinary
        assertEquals("x", binary.left?.text)
        assertNull(binary.right)

        val equation = expression("\$x^_1\$") as PsiEquation
        val attach = equation.body.expressions.single() as PsiMathAttach
        assertNull(attach.top)
        assertEquals("1", attach.bottom?.text)
    }
}

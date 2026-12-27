package dev.thynanami.idea.typst

import com.intellij.testFramework.LexerTestCase
import dev.thynanami.idea.typst.psi.lexer.TypstLexer
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
internal class LexerTest(private val directory: String) : LexerTestCase() {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun directories() = Suite.directories
    }

    override fun createLexer() = TypstLexer()
    override fun getDirPath() = Suite.path

    @Test
    fun restart() {
        for (case in Suite.cases(directory)) {
            try {
                checkCorrectRestart(case.source)
                checkCorrectRestartUsingPosition(case.source)
            } catch (failure: AssertionError) {
                throw AssertionError("${case.file} ${case.name}", failure)
            }
        }
    }
}

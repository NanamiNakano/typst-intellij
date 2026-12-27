package dev.thynanami.idea.typst.psi

import com.intellij.testFramework.LexerTestCase
import dev.thynanami.idea.typst.Suite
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
        for (file in Suite.files(directory)) {
            for ((name, source) in Suite.cases(file)) {
                try {
                    checkCorrectRestart(source)
                    checkCorrectRestartUsingPosition(source)
                } catch (failure: AssertionError) {
                    throw AssertionError("$file $name", failure)
                }
            }
        }
    }
}

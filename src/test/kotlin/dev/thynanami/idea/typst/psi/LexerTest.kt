package dev.thynanami.idea.typst.psi

import com.intellij.testFramework.LexerTestCase
import dev.thynanami.idea.typst.Suite
import dev.thynanami.idea.typst.psi.lexer.TypstLexer

class LexerTest : LexerTestCase() {
    override fun createLexer() = TypstLexer()
    override fun getDirPath() = Suite.path

    fun testRestart() {
        for ((file, name, source) in Suite) {
            try {
                checkCorrectRestart(source)
                checkCorrectRestartUsingPosition(source)
            } catch (failure: AssertionError) {
                throw AssertionError("$file/$name", failure)
            }
        }
    }
}

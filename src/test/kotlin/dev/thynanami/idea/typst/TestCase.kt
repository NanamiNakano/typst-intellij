package dev.thynanami.idea.typst

import com.intellij.psi.PsiDocumentManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.thynanami.idea.typst.psi.TypstFile
import dev.thynanami.idea.typst.psi.parser.TypstParserDefinition
import com.intellij.testFramework.ParsingTestCase as PlatformParsingTestCase

abstract class EditorTestCase : BasePlatformTestCase() {
    override fun getTestDataPath() = Suite.path

    protected fun configure(source: String) = myFixture.configureByText("notes.typ", source) as TypstFile

    /** Make the edit visible to both the editor and PSI before returning. */
    protected fun typeAt(offset: Int, text: String) {
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(offset)
        myFixture.type(text)
        PsiDocumentManager.getInstance(project).commitDocument(editor.document)
    }
}

abstract class ParsingTestCase : PlatformParsingTestCase("", "typ", TypstParserDefinition()) {
    override fun getTestDataPath() = Suite.path

    protected fun parse(name: String, source: String) = parseFile(name, source) as TypstFile
}

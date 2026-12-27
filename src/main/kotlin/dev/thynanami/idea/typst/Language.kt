package dev.thynanami.idea.typst

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.util.IconLoader
import java.io.Serial

object TypstLanguage : Language("Typst") {
    @Serial
    private fun readResolve(): Any = TypstLanguage
}

object TypstFileType : LanguageFileType(TypstLanguage) {
    private val icon = IconLoader.getIcon("/icons/typst.svg", TypstFileType::class.java)

    override fun getName() = "Typst"

    override fun getDescription() = "Typst document"

    override fun getDefaultExtension() = "typ"

    override fun getIcon() = icon
}

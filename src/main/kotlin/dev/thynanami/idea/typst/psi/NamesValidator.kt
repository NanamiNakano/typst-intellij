package dev.thynanami.idea.typst.psi

import com.intellij.openapi.project.Project
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.lexer.CODE
import dev.thynanami.idea.typst.psi.lexer.SyntaxLexer
import com.intellij.lang.refactoring.NamesValidator as PlatformNamesValidator
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

class NamesValidator : PlatformNamesValidator {
    override fun isKeyword(name: String, project: Project?): Boolean {
        val kind = codeToken(name) ?: return false
        return kind in KEYWORD || kind == Kind.BOOL
    }

    override fun isIdentifier(name: String, project: Project?) = codeToken(name) == Kind.IDENT

    private fun codeToken(name: String): IElementType? {
        val lexer = SyntaxLexer()
        lexer.start(name, 0, name.length, CODE)
        return lexer.tokenType.takeIf { lexer.tokenEnd == name.length }
    }
}

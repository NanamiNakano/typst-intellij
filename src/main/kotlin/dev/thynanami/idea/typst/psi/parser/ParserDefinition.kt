package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiParser
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import dev.thynanami.idea.typst.psi.COMMENTS
import dev.thynanami.idea.typst.psi.STRINGS
import dev.thynanami.idea.typst.psi.SyntaxKind
import dev.thynanami.idea.typst.psi.TYPST_FILE
import dev.thynanami.idea.typst.psi.TypstFile
import dev.thynanami.idea.typst.psi.WHITESPACE
import dev.thynanami.idea.typst.psi.lexer.TypstLexer

class TypstParserDefinition : ParserDefinition {
    override fun createLexer(project: Project?) = TypstLexer()

    override fun createParser(project: Project?): PsiParser = SyntaxParser

    override fun getFileNodeType() = TYPST_FILE

    override fun getWhitespaceTokens() = WHITESPACE

    override fun getCommentTokens() = COMMENTS

    override fun getStringLiteralElements() = STRINGS

    override fun createElement(node: ASTNode): PsiElement = SyntaxKind.Factory.createElement(node)

    override fun createFile(viewProvider: FileViewProvider) = TypstFile(viewProvider)
}

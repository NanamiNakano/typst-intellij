package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.ASTNode
import com.intellij.lang.Language
import com.intellij.lang.PsiBuilderFactory
import com.intellij.openapi.project.Project
import com.intellij.psi.tree.IReparseableElementType
import com.intellij.psi.tree.IReparseableLeafElementType
import com.intellij.psi.util.PsiTreeUtil
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.SyntaxTokenType
import dev.thynanami.idea.typst.psi.TYPST_FILE
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.lexer.CODE
import dev.thynanami.idea.typst.psi.lexer.MARKUP
import dev.thynanami.idea.typst.psi.lexer.ModeLexer
import dev.thynanami.idea.typst.psi.lexer.SyntaxLexer
import dev.thynanami.idea.typst.psi.syntaxKindName
import dev.thynanami.idea.typst.psi.tree.PsiText
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private const val RESERVED_ANCESTOR_DEPTH = MAX_DEPTH / 2

class BlockElementType(constantName: String) : IReparseableElementType(syntaxKindName(constantName), TypstLanguage) {
    override fun isLeftBound() = true

    override fun isReparseable(currentNode: ASTNode, newText: CharSequence, fileLanguage: Language, project: Project): Boolean {
        if (!currentNode.hasMatchingDelimiters(newText)) return false
        // Two adjacent backticks can merge with a following raw opener.
        if (this == Kind.RAW && newText.length == 2) return false
        val parents = generateSequence(currentNode.treeParent) { it.treeParent }
        if (parents.elementAtOrNull(RESERVED_ANCESTOR_DEPTH - 1) != null) return false
        return !currentNode.hasListMarkerLaterOnLine()
    }

    private fun ASTNode.hasMatchingDelimiters(newText: CharSequence): Boolean {
        val open = firstChildNode ?: return false
        val last = lastChildNode ?: return false
        val close = if (elementType == Kind.ARGS && last.elementType == Kind.CONTENT_BLOCK) last.lastChildNode else last
        if (open.elementType !is SyntaxTokenType || close?.elementType !is SyntaxTokenType) return false
        return newText.length >= 2 && newText.first() == open.chars.first() && newText.last() == close.chars.last()
    }

    override fun createNode(text: CharSequence?): ASTNode? {
        if (text == null) return null
        return when (this) {
            Kind.CODE_BLOCK -> reparse(text, CODE) { codeBlock() }
            Kind.CONTENT_BLOCK -> reparse(text, CODE) { contentBlock() }
            Kind.ARGS -> reparse(text, CODE) { arguments() }
            Kind.EQUATION -> reparse(text, MARKUP) { equation() }
            Kind.RAW -> reparse(text, MARKUP) {
                if (!at(Kind.RAW_DELIM)) return null
                raw()
            }
            else -> null
        }
    }

    private inline fun reparse(text: CharSequence, initialMode: Int, parse: Parser.() -> Unit): ASTNode? {
        val lexer = ModeLexer(initialMode)
        val builder = PsiBuilderFactory.getInstance().createBuilder(TypstParserDefinition(), lexer, text)
        if (lexer.firstLookaheadEnd != text.length || text.listDependsOnStartColumn(lexer.firstListMarker)) return null
        val parser = Parser(builder)
        parser.depth = RESERVED_ANCESTOR_DEPTH
        parser.parse()
        if (!parser.balanced || !parser.eof()) return null
        return builder.treeBuilt
    }

    private fun CharSequence.listDependsOnStartColumn(marker: Int) =
        marker >= 0 && !hasNewlines(0, marker) && hasNewlines(marker, length)
}

internal class TextElementType : SyntaxTokenType("Text"), IReparseableLeafElementType<ASTNode> {
    override fun reparseLeaf(leaf: ASTNode, newText: CharSequence): ASTNode? {
        val markup = leaf.treeParent ?: return null
        if (markup.elementType != Kind.MARKUP) return null
        when (markup.treeParent?.elementType) {
            TYPST_FILE, Kind.CONTENT_BLOCK, Kind.HEADING, Kind.LIST_ITEM, Kind.ENUM_ITEM -> Unit
            else -> return null
        }

        if (!leaf.treePrev.isTextBoundary(left = true)) return null
        val right = leaf.treeNext ?: PsiTreeUtil.nextLeaf(leaf.psi)?.node
        if (!right.isTextBoundary(left = false)) return null

        val lexer = SyntaxLexer()
        fun isSingleTextToken(text: CharSequence): Boolean {
            lexer.start(text)
            return lexer.tokenType == Kind.TEXT && lexer.tokenEnd == text.length
        }
        if (!isSingleTextToken(leaf.chars) || !isSingleTextToken(newText)) return null
        if (leaf.hasListMarkerLaterOnLine()) return null
        return PsiText(newText.toString())
    }
}

private fun ASTNode?.isTextBoundary(left: Boolean) = when {
    this == null -> true
    elementType == Kind.SPACE -> !left || chars.hasNewlines(0, textLength)
    elementType == Kind.PARBREAK -> true
    elementType == Kind.RIGHT_BRACKET -> !left
    elementType == Kind.SHORTHAND -> text == "~"
    else -> false
}

private fun ASTNode.hasListMarkerLaterOnLine(): Boolean {
    var next = PsiTreeUtil.nextLeaf(psi)
    while (next != null) {
        val node = next.node
        when (node.elementType) {
            Kind.LIST_MARKER, Kind.ENUM_MARKER, Kind.TERM_MARKER -> return true
        }
        if (node.chars.hasNewlines(0, node.textLength)) break
        next = PsiTreeUtil.nextLeaf(next)
    }
    return false
}

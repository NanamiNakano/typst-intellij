package dev.thynanami.idea.typst.highlighting

import com.intellij.lexer.DelegateLexer
import com.intellij.lexer.LexerPosition
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.TypstLanguage
import dev.thynanami.idea.typst.psi.ATOMIC_CODE_EXPRESSION
import dev.thynanami.idea.typst.psi.CALL_OPENERS
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.LITERAL
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.lexer.TypstLexer
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal val FUNCTION = IElementType("Function", TypstLanguage)
internal val INTERPOLATED = IElementType("Interpolated", TypstLanguage)
internal val PUNCTUATION = IElementType("Punctuation", TypstLanguage)

private val HASH_TARGETS = TokenSet.andNot(
    ATOMIC_CODE_EXPRESSION, TokenSet.create(Kind.LABEL, Kind.DOLLAR, Kind.RAW, Kind.RAW_DELIM),
)

internal class HighlightingLexer : DelegateLexer(TypstLexer()) {
    private class Group(val parent: Group? = null, val close: IElementType? = null, val punctuation: Boolean = false) {
        var interpolation = false
        var statement = false
        val code get() = close == Kind.RIGHT_BRACE || close == Kind.RIGHT_PAREN || interpolation || statement
    }

    private var group = Group()
    private var hash: LexerPosition? = null

    override fun getTokenStart() = hash?.offset ?: delegate.tokenStart
    override fun getTokenEnd() = if (hash == null) delegate.tokenEnd else delegate.tokenStart
    override fun getState() = hash?.state ?: delegate.state

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        super.start(buffer, startOffset - initialState, endOffset, 0)
        group = Group()
        locateHash()
        while (tokenStart < startOffset && tokenType != null) advance()
    }

    private fun locateHash() {
        hash = null
        if (delegate.tokenType != Kind.HASH) return
        hash = delegate.currentPosition
        delegate.advance()
        val head = delegate.tokenType
        group.statement = KEYWORD.contains(head) && !LITERAL.contains(head)
        group.interpolation = ATOMIC_CODE_EXPRESSION.contains(head) && !group.statement
    }

    override fun getTokenType(): IElementType? {
        if (hash != null && !HASH_TARGETS.contains(delegate.tokenType)) return Kind.HASH
        return when (val kind = delegate.tokenType) {
            Kind.IDENT, Kind.MATH_IDENT -> when {
                startsCall(kind) -> FUNCTION
                group.interpolation -> INTERPOLATED
                else -> kind
            }
            Kind.LEFT_PAREN, Kind.LEFT_BRACE, Kind.LEFT_BRACKET -> if (group.code) PUNCTUATION else kind
            group.close -> if (group.punctuation) PUNCTUATION else kind
            else -> kind
        }
    }

    private fun startsCall(kind: IElementType): Boolean {
        val end = delegate.tokenEnd
        if (end == bufferEnd) return false
        return bufferSequence[end] == '(' || kind == Kind.IDENT && bufferSequence[end] == '['
    }

    override fun advance() {
        if (hash == null) {
            val kind = delegate.tokenType ?: return
            val start = delegate.tokenStart
            delegate.advance()
            updateGroup(kind, start)
        }
        locateHash()
    }

    private fun updateGroup(kind: IElementType, start: Int) {
        if (delegate.state == 0) {
            if (group.parent != null || group.code) group = Group()
            return
        }
        when (kind) {
            group.close if (kind != Kind.DOLLAR || !group.interpolation) -> group = group.parent ?: return
            Kind.DOLLAR, Kind.RAW_DELIM -> group = Group(group, kind)
            Kind.LEFT_BRACKET -> group = Group(group, Kind.RIGHT_BRACKET, group.code)
            Kind.LEFT_BRACE if group.code -> group = Group(group, Kind.RIGHT_BRACE, true)
            Kind.LEFT_PAREN if group.code -> group = Group(group, Kind.RIGHT_PAREN, true)
            Kind.SEMICOLON, Kind.PARBREAK -> group.statement = false
            Kind.SPACE if group.statement && bufferSequence.hasNewlines(start, delegate.tokenStart) -> group.statement = false
        }
        val next = delegate.tokenType
        group.interpolation = group.interpolation &&
            (next == Kind.DOT || CALL_OPENERS.contains(next) || kind == Kind.DOT && next == Kind.IDENT)
    }
}

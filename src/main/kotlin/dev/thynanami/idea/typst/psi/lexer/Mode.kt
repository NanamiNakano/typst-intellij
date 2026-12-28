package dev.thynanami.idea.typst.psi.lexer

import com.intellij.lexer.DelegateLexer
import com.intellij.lexer.Lexer
import com.intellij.lexer.LookAheadLexer
import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.ATOMIC_CODE_EXPRESSION
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.BINARY_OPERATOR
import dev.thynanami.idea.typst.psi.CALL_OPENERS
import dev.thynanami.idea.typst.psi.CODE_EXPRESSION
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.PATTERN
import dev.thynanami.idea.typst.psi.PATTERN_LEAF
import dev.thynanami.idea.typst.psi.STATEMENT
import dev.thynanami.idea.typst.psi.SyntaxTokenType
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.UNARY_OPERATOR
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.isIndented
import dev.thynanami.idea.typst.psi.isTerminator
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal val FUNCTION = SyntaxTokenType("Function")
internal val INTERPOLATED = SyntaxTokenType("Interpolated")
internal val PUNCTUATION = SyntaxTokenType("Punctuation")

private val CODE_DELIMITERS = TokenSet.create(
    Kind.LEFT_PAREN, Kind.RIGHT_PAREN, Kind.LEFT_BRACE, Kind.RIGHT_BRACE, Kind.LEFT_BRACKET, Kind.RIGHT_BRACKET,
)
private val HASH_TARGETS = TokenSet.andNot(
    ATOMIC_CODE_EXPRESSION, TokenSet.create(Kind.LABEL, Kind.DOLLAR, Kind.RAW, Kind.RAW_DELIM),
)

// DelegateLexer uses LexerBase positions, which retain the restart distance of each token.
class TypstLexer(highlighting: Boolean = false) : DelegateLexer(ModeLexer(highlighting = highlighting))

// IntelliJ tokenizes before parsing, so the lexer must find where embedded code and math end.
internal class ModeLexer(
    private val initialMode: Int = MARKUP,
    private val highlighting: Boolean = false,
    private val input: SyntaxLexer = SyntaxLexer(),
) : LookAheadLexer(input) {

    var firstLookaheadEnd = 0
        private set
    var firstListMarker = -1
        private set

    private var source: CharSequence = ""
    private var origin = 0
    private var restartAfter = 0
    private var depth = 0
    private var committed = 0
    private var lastEnd = 0
    private var newline = false
    private var paragraphBreak = false

    override fun getBufferSequence() = source

    // State zero promises that an edit can be re-lexed without revisiting earlier tokens.
    override fun getState() = tokenStart - origin

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        depth = 0
        restartAfter = 0
        firstListMarker = -1
        source = buffer
        super.start(buffer, startOffset - initialState, endOffset, initialMode)
        firstLookaheadEnd = input.tokenStart
        while (tokenStart < startOffset && tokenType != null) advance()
    }

    override fun lookAhead(baseLexer: Lexer) {
        if (input.tokenStart >= restartAfter) origin = input.tokenStart
        restartAfter = maxOf(restartAfter, input.lookaheadEnd)
        when (input.tokenType) {
            Kind.LEFT_BRACE if input.state == CODE -> group()
            Kind.LEFT_BRACKET if input.state == CODE -> content()
            Kind.LEFT_PAREN if input.state == CODE -> arguments()
            Kind.HASH -> embedded()
            Kind.DOLLAR -> equation()
            else -> take()
        }
    }

    private fun switch(mode: Int, offset: Int) = input.start(input.bufferSequence, offset, bufferEnd, mode)

    override fun addToken(endOffset: Int, type: IElementType?) {
        if (cacheSize and 1023 == 1023) ProgressManager.checkCanceled()
        if (highlighting && cacheSize > 0 && CALL_OPENERS.contains(type)) {
            when (getCachedType(cacheSize - 1)) {
                Kind.IDENT, Kind.MATH_IDENT, INTERPOLATED -> replaceCachedType(cacheSize - 1, FUNCTION)
            }
        }
        super.addToken(endOffset, type)
    }

    private fun take(mode: Int? = null) {
        val end = input.tokenEnd
        if (input.tokenType == Kind.RAW) source.splitRaw(input.tokenStart, end, ::addToken)
        else addToken(input.tokenType)
        if (highlighting && (input.state == CODE || mode == CODE) && CODE_DELIMITERS.contains(input.tokenType)) {
            replaceCachedType(cacheSize - 1, PUNCTUATION)
        }
        if (mode == null) input.advance() else switch(mode, end)
        commit()
    }

    private fun commit() {
        committed = cacheSize
        lastEnd = input.tokenStart
        newline = false
        paragraphBreak = false
    }

    // Pending whitespace and comments belong to the enclosing mode. Edits
    // beyond them can still change where the inner expression ends.
    private fun leaveMode(outer: Int) {
        restartAfter = maxOf(restartAfter, input.tokenStart)
        resetCacheSize(committed)
        switch(outer, lastEnd)
        newline = false
        paragraphBreak = false
    }

    private inline fun scoped(body: () -> Unit) {
        if (depth >= MAX_DEPTH) {
            if (input.tokenType != null) take()
            return
        }
        depth++
        body()
        depth--
    }

    private fun content() {
        val outer = input.state
        take(MARKUP)
        markup(atStart = true)
        if (input.tokenType == Kind.RIGHT_BRACKET) take(outer)
    }

    // In [*[x*] the '[' inside the stars cannot hide the content block's closing ']'.
    private fun markup(
        atStart: Boolean,
        mode: AtNewline = AtNewline.Continue,
        stop: IElementType? = null,
        listMarker: Int = 0,
    ): Unit = scoped {
        var first = atStart
        var brackets = 0
        while (true) {
            skipTrivia()
            val kind = input.tokenType ?: break
            if (kind == stop || kind == Kind.RIGHT_BRACKET && brackets == 0) break
            if (newline && mode.stopAt(kind, paragraphBreak) { source.isIndented(input.tokenStart, listMarker) }) break
            val lineStart = first || newline
            first = false
            when (kind) {
                Kind.LEFT_BRACKET -> {
                    brackets++
                    take()
                }
                Kind.RIGHT_BRACKET -> {
                    brackets--
                    take()
                }
                Kind.HASH -> embedded()
                Kind.DOLLAR -> equation()
                Kind.REF_MARKER -> {
                    take()
                    if (input.tokenType == Kind.LEFT_BRACKET) content()
                }
                Kind.STAR, Kind.UNDERSCORE -> {
                    take()
                    markup(false, AtNewline.StopAtParagraphBreak, kind)
                    if (!paragraphBreak && input.tokenType == kind) take()
                }
                Kind.HEADING_MARKER -> {
                    take()
                    if (lineStart) markup(false, AtNewline.Stop, Kind.LABEL)
                }
                Kind.LIST_MARKER, Kind.ENUM_MARKER, Kind.TERM_MARKER -> {
                    val marker = input.tokenStart
                    take()
                    if (!lineStart) continue
                    if (firstListMarker < 0) firstListMarker = marker
                    if (kind == Kind.TERM_MARKER) {
                        markup(false, AtNewline.Stop, Kind.COLON)
                        if (input.tokenType == Kind.COLON && (!newline || source.isIndented(input.tokenStart, marker))) take()
                    }
                    markup(true, AtNewline.RequireColumn, listMarker = marker)
                }
                else -> take()
            }
        }
    }

    private fun equation() = scoped {
        val outer = input.state
        take(MATH)
        val calls = ArrayDeque<Boolean>()
        var afterIdentifier = false
        var atArgumentStart = false
        var needsOperand = false
        while (input.tokenType != null) {
            val kind = input.tokenType
            if (TRIVIA.contains(kind)) {
                afterIdentifier = false
                skipTrivia()
                continue
            }
            if (atArgumentStart) {
                atArgumentStart = false
                if (mathArgumentPrefix()) {
                    afterIdentifier = false
                    continue
                }
            }
            when (kind) {
                Kind.DOLLAR -> {
                    take(outer)
                    return@scoped
                }
                Kind.HASH -> embedded()
                Kind.LEFT_BRACE, Kind.LEFT_PAREN -> {
                    atArgumentStart = afterIdentifier && kind == Kind.LEFT_PAREN
                    calls.addLast(atArgumentStart)
                    take()
                }
                Kind.RIGHT_PAREN, Kind.RIGHT_BRACE -> {
                    // After a root or infix operator, a delimiter can be its operand.
                    if (!needsOperand && (kind == Kind.RIGHT_PAREN || calls.lastOrNull() == false)) {
                        calls.removeLastOrNull()
                    }
                    take()
                }
                Kind.COMMA, Kind.SEMICOLON -> {
                    atArgumentStart = !needsOperand && calls.lastOrNull() == true
                    take()
                }
                Kind.MATH_IDENT -> {
                    take()
                    val text = input.bufferSequence
                    var position = lastEnd
                    while (position + 1 < bufferEnd && text[position] == '.' &&
                        isMathIdentifierStart(Character.codePointAt(text, position + 1))
                    ) {
                        addToken(position + 1, Kind.DOT)
                        position = text.mathIdentifierEnd(position + 1, bufferEnd)
                        addToken(position, Kind.MATH_IDENT)
                    }
                    if (position != lastEnd) {
                        switch(MATH, position)
                        commit()
                    }
                }
                else -> take()
            }
            afterIdentifier = kind == Kind.MATH_IDENT
            needsOperand = kind == Kind.ROOT || kind == Kind.SLASH || kind == Kind.HAT || kind == Kind.UNDERSCORE
        }
        // An unclosed equation leaves its trailing trivia outside the equation.
        leaveMode(outer)
    }

    private fun mathArgumentPrefix(): Boolean {
        val text = input.bufferSequence
        val start = input.tokenStart
        if (text.startsWith("..", start)) {
            val end = start + 2
            if (text.spaceOrEnd(end, bufferEnd) || text[end] in ".,;)$") return false
            addToken(end, Kind.DOTS)
            switch(MATH, end)
        } else {
            if (!isIdentifierStart(Character.codePointAt(text, start))) return false
            val colon = text.identifierEnd(start, bufferEnd)
            if (colon == bufferEnd || text[colon] != ':' || text.startsWith(":=", colon) || text.startsWith("::=", colon)) {
                return false
            }
            addToken(colon, if (colon == start + 1 && text[start] == '_') Kind.ERROR else Kind.IDENT)
            val end = nextGraphemeEnd(text, colon, bufferEnd)
            addToken(end, Kind.COLON)
            switch(MATH, end)
        }
        commit()
        return true
    }

    private fun embedded() {
        val outer = input.state
        val hash = cacheSize
        take(CODE)
        val head = input.tokenType
        if (TRIVIA.contains(head)) {
            accept(Kind.ERROR)
        } else {
            val statement = STATEMENT.contains(head)
            expression(atomic = true, interpolateFields = highlighting)
            when (code()) {
                Kind.SEMICOLON -> if (statement || adjacent) take()
                Kind.ERROR -> if (statement) take()
            }
        }
        leaveMode(outer)
        if (highlighting && HASH_TARGETS.contains(head) && cacheSize > hash + 1) {
            if (getCachedType(hash + 1) == Kind.IDENT) replaceCachedType(hash + 1, INTERPOLATED)
            replaceCachedType(hash, getCachedType(hash + 1))
        }
    }

    private val adjacent get() = input.tokenStart == lastEnd

    private fun skipTrivia() {
        while (TRIVIA.contains(input.tokenType)) {
            when (input.tokenType) {
                Kind.PARBREAK -> {
                    newline = true
                    paragraphBreak = true
                }
                Kind.SPACE -> if (!newline) newline = source.hasNewlines(input.tokenStart, input.tokenEnd)
            }
            advanceLexer(input)
        }
    }

    private fun code(): IElementType? {
        skipTrivia()
        return if (newline) null else input.tokenType
    }

    private fun accept(kind: IElementType): Boolean {
        if (code() != kind) return false
        take()
        return true
    }

    private fun expect(kind: IElementType): Boolean {
        val actual = code()
        if (actual == kind || actual == Kind.ERROR || kind == Kind.IDENT && KEYWORD.contains(actual)) take()
        return actual == kind
    }

    private fun group() {
        if (input.tokenType == Kind.LEFT_BRACKET) return content()
        val closers = ArrayDeque<IElementType>()
        do {
            skipTrivia()
            when (val kind = input.tokenType) {
                null, Kind.RIGHT_BRACKET -> return
                Kind.LEFT_PAREN, Kind.LEFT_BRACE -> {
                    closers.addLast(if (kind == Kind.LEFT_PAREN) Kind.RIGHT_PAREN else Kind.RIGHT_BRACE)
                    take()
                }
                // Leave a mismatched closer for the enclosing group.
                Kind.RIGHT_PAREN, Kind.RIGHT_BRACE -> if (closers.removeLast() == kind) take()
                Kind.SEMICOLON -> if (closers.last() == Kind.RIGHT_PAREN) closers.removeLast() else take()
                Kind.LEFT_BRACKET -> content()
                Kind.DOLLAR -> equation()
                Kind.IMPORT -> moduleImport(closers.last() == Kind.RIGHT_PAREN)
                else -> take()
            }
        } while (closers.isNotEmpty())
    }

    private fun block() {
        when (code()) {
            Kind.LEFT_BRACE, Kind.LEFT_BRACKET -> group()
            Kind.ERROR -> take()
        }
    }

    private fun arguments() {
        if (input.tokenType == Kind.LEFT_PAREN) group()
        while (input.tokenType == Kind.LEFT_BRACKET) content()
    }

    private fun pattern() {
        val head = code() ?: return
        when {
            head == Kind.LEFT_PAREN -> group()
            head == Kind.UNDERSCORE || head == Kind.ERROR || KEYWORD.contains(head) -> take()
            PATTERN_LEAF.contains(head) -> expression(atomic = true)
        }
    }

    private fun expression(atomic: Boolean = false, interpolateFields: Boolean = false) {
        if (code() == null) return
        scoped {
            while (true) {
                val head = code() ?: break
                if (!atomic && UNARY_OPERATOR.contains(head)) {
                    take()
                    continue
                }
                if (atomic || CODE_EXPRESSION.contains(head) || head == Kind.ERROR) primary(head, atomic)
                val canBeParameters = head == Kind.IDENT || head == Kind.UNDERSCORE || head == Kind.LEFT_PAREN
                if (!atomic && canBeParameters && accept(Kind.ARROW)) continue
                while (true) {
                    val next = code() ?: return@scoped
                    when {
                        adjacent && CALL_OPENERS.contains(next) -> arguments()
                        next == Kind.DOT && (!atomic || adjacent && fieldFollows()) -> {
                            take()
                            expect(Kind.IDENT)
                            if (interpolateFields && getCachedType(cacheSize - 1) == Kind.IDENT) {
                                replaceCachedType(cacheSize - 1, INTERPOLATED)
                            }
                        }
                        else -> break
                    }
                }
                if (atomic) break
                when (val binaryOperator = code()) {
                    Kind.NOT -> {
                        take()
                        if (!expect(Kind.IN)) break
                    }
                    else -> if (BINARY_OPERATOR.contains(binaryOperator)) take() else break
                }
            }
        }
    }

    private fun primary(head: IElementType, atomic: Boolean) {
        when (head) {
            Kind.LEFT_PAREN, Kind.LEFT_BRACE, Kind.LEFT_BRACKET -> group()
            Kind.DOLLAR -> equation()
            Kind.CONTEXT -> {
                take()
                // An atomic expression consumes the unexpected token even at
                // a line break. At EOF this commits any preceding code trivia.
                if (atomic && code() == null) {
                    if (input.tokenType == null) commit() else take()
                } else expression(atomic)
            }
            Kind.LET -> {
                take()
                val named = accept(Kind.IDENT)
                val closure = named && code() == Kind.LEFT_PAREN && adjacent
                if (closure) group() else if (!named) pattern()
                // Mandatory '=' consumes an erroneous token before leaving code mode.
                val assigned = if (closure || !named) expect(Kind.EQ) else accept(Kind.EQ)
                if (assigned) expression()
            }
            Kind.SET -> {
                take()
                expect(Kind.IDENT)
                while (accept(Kind.DOT)) expect(Kind.IDENT)
                accept(Kind.ERROR)
                if (code() == Kind.LEFT_PAREN || adjacent && input.tokenType == Kind.LEFT_BRACKET) arguments()
                if (accept(Kind.IF)) expression()
            }
            Kind.SHOW -> {
                take()
                if (code() != Kind.COLON) expression()
                if (accept(Kind.COLON)) expression()
            }
            Kind.IF -> {
                do {
                    take()
                    expression()
                    block()
                    if (!accept(Kind.ELSE)) return
                } while (code() == Kind.IF)
                block()
            }
            Kind.WHILE, Kind.FOR -> {
                take()
                if (head == Kind.FOR) {
                    pattern()
                    if (accept(Kind.COMMA) && PATTERN.contains(code())) pattern()
                    expect(Kind.IN)
                }
                expression()
                block()
            }
            Kind.IMPORT -> moduleImport()
            Kind.INCLUDE, Kind.RETURN -> {
                take()
                if (head != Kind.RETURN || CODE_EXPRESSION.contains(code())) expression()
            }
            else -> take()
        }
    }

    private fun moduleImport(allowNewlines: Boolean = false) {
        take()
        expression()
        if (accept(Kind.AS)) expect(Kind.IDENT)
        if (!accept(Kind.COLON) || accept(Kind.STAR)) return
        val parenthesized = accept(Kind.LEFT_PAREN)
        // Import paths cannot nest. Even on an error the first closing delimiter ends the list.
        while (true) {
            skipTrivia()
            if (input.tokenType.isTerminator() || newline && !parenthesized && !allowNewlines) break
            take()
        }
        if (parenthesized && input.tokenType == Kind.RIGHT_PAREN) take()
    }

    private fun fieldFollows(): Boolean {
        val text = input.bufferSequence
        val start = input.tokenEnd
        if (start == bufferEnd || !isIdentifierStart(Character.codePointAt(text, start))) return false
        return text[start] != '_' ||
            start + 1 < bufferEnd && isIdentifierContinue(Character.codePointAt(text, start + 1))
    }
}

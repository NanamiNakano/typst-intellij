package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.ASTNode
import com.intellij.lang.LightPsiParser
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.lang.WhitespacesAndCommentsBinder
import com.intellij.lang.WhitespacesBinders
import com.intellij.lang.impl.PsiBuilderAdapter
import com.intellij.lang.parser.GeneratedParserUtilBase.consumeTokenFast
import com.intellij.lang.parser.GeneratedParserUtilBase.nextTokenIsFast
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.isIndented
import dev.thynanami.idea.typst.psi.lexer.lexicalError
import dev.thynanami.idea.typst.psi.renderDiagnostic
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal object SyntaxParser : PsiParser, LightPsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        parseLight(root, builder)
        return builder.treeBuilt
    }

    override fun parseLight(root: IElementType, builder: PsiBuilder) {
        val parser = Parser(builder)
        val file = builder.mark()
        parser.markup(atStart = true, wrapTrivia = true, topLevel = true)
        file.done(root)
    }
}

internal class Parser(builder: PsiBuilder) : PsiBuilderAdapter(builder) {
    init {
        // Skip trivia without letting PsiBuilder replace Space and Parbreak with WHITE_SPACE.
        builder.enforceCommentTokens(TRIVIA)
    }

    var depth = 0
    var balanced = true
        private set
    val groupRoles = HashMap<Int, IElementType>()

    private var mode = AtNewline.Continue
    private var modeStart = -1

    // Newlines in whitespace count, those inside comments do not.
    private var triviaIndex = -1
    private var newline = false
    private var paragraphBreak = false

    fun hadNewline(): Boolean {
        delegate.tokenType // Finish skipping pending whitespace and comments.
        val index = rawTokenIndex()
        if (index == triviaIndex) return newline
        triviaIndex = index
        newline = false
        paragraphBreak = false
        var i = -1
        while (TRIVIA.contains(rawLookup(i))) {
            when (rawLookup(i)) {
                Kind.PARBREAK -> {
                    paragraphBreak = true
                    newline = true
                    break
                }
                Kind.SPACE -> if (!newline) {
                    newline = originalText.hasNewlines(rawTokenTypeStart(i), rawTokenTypeStart(i + 1))
                }
            }
            i--
        }
        return newline
    }

    override fun getTokenType(): IElementType? {
        val kind = delegate.tokenType ?: return null
        if (mode == AtNewline.Continue || !hadNewline() || currentOffset == modeStart) return kind
        val stop = mode.stopAt(kind, paragraphBreak) { originalText.isIndented(currentOffset, modeStart) }
        return if (stop) null else kind
    }

    override fun eof() = tokenType == null

    inline fun <R> withNewlineMode(next: AtNewline, body: () -> R): R {
        val previousMode = mode
        val previousModeStart = modeStart
        mode = next
        modeStart = when (next) {
            AtNewline.ContextualContinue, AtNewline.RequireColumn -> currentOffset
            else -> -1
        }
        try {
            return body()
        } finally {
            mode = previousMode
            modeStart = previousModeStart
        }
    }

    fun at(kind: IElementType) = nextTokenIsFast(this, kind)
    fun at(set: TokenSet) = nextTokenIsFast(this, set)

    fun adjacent(): Boolean {
        delegate.tokenType
        return !TRIVIA.contains(rawLookup(-1))
    }

    fun directlyAt(kind: IElementType) = at(kind) && adjacent()
    fun eatIf(kind: IElementType) = consumeTokenFast(this, kind)

    fun convertAndEat(kind: IElementType) {
        remapCurrentTokenAndRestoreOnRollback(kind)
        advanceLexer()
    }

    fun expect(kind: IElementType): Boolean {
        if (eatIf(kind)) return true
        if (kind == Kind.IDENT && at(KEYWORD)) {
            trimErrors()
            expectedKeyword("identifier")
        } else expected(kind.description())
        return false
    }

    // Keep both boundaries so a missing close can mark just the opener, even
    // after parsing an arbitrary number of children and intervening comments.
    fun openDelimiter(): Delimiter {
        val start = mark()
        advanceLexer()
        return Delimiter(start, mark())
    }

    fun closeDelimiter(open: Delimiter, kind: IElementType): Boolean {
        val closed = (kind != Kind.RIGHT_BRACE || tokenText == "}") && eatIf(kind)
        if (!closed) balanced = false
        if (closed) open.start.drop() else open.start.reportBefore(open.end, "unclosed delimiter")
        open.end.drop()
        return closed
    }

    fun PsiBuilder.Marker.report(message: String, vararg hints: String) {
        error(renderDiagnostic(message, hints.asList()))
    }

    fun PsiBuilder.Marker.reportBefore(before: PsiBuilder.Marker, message: String, vararg hints: String) {
        errorBefore(renderDiagnostic(message, hints.asList()), before)
    }

    // Look through skipped trivia, but never through an enclosing production.
    // PsiBuilder rolls these markers back along with speculative group parses.
    private fun trailingError(): PsiBuilder.Marker? {
        val last = latestDoneMarker as? PsiBuilder.Marker ?: return null
        if (last.tokenType != TokenType.ERROR_ELEMENT) return null
        for (i in last.endIndex - rawTokenIndex() until 0) {
            if (!TRIVIA.contains(rawLookup(i))) return null
        }
        return last
    }

    fun afterMissingToken(): Boolean {
        val last = trailingError() ?: return false
        return last.startIndex == last.endIndex
    }

    private fun trimErrors() {
        while (true) {
            val last = trailingError() ?: return
            if (last.startIndex != last.endIndex) return
            last.drop()
        }
    }

    fun expectedKeyword(thing: String) {
        val message = "expected $thing, found ${tokenType!!.description()}"
        val hint = keywordHint(tokenText!!)
        val keyword = mark()
        advanceLexer()
        keyword.report(message, hint)
    }

    // A markup body owns its trailing trivia, even when an unclosed block
    // is later replaced by an error (e.g. an invalid binding pattern).
    private var flushedAt = -1
    val triviaFlushed get() = flushedAt == rawTokenIndex()

    fun flushTrivia() {
        flushedAt = rawTokenIndex()
    }

    fun expected(thing: String, operand: PsiBuilder.Marker? = null) {
        if (at(Kind.ERROR)) return unexpected()
        if (trailingError() != null) return
        if (operand != null && !adjacent()) {
            // Inserting a missing left operand before trivia shifts the expression
            // start to the last trivia token if a binary operator follows.
            operand.precede().reportBefore(operand, "expected $thing")
            operand.setCustomEdgeTokenBinders(MissingOperand, null)
        } else {
            mark().report("expected $thing")
        }
    }

    // Recovery can consume a lexer error or suppress a second error. Attach
    // suggestions to whichever diagnostic actually survived.
    fun hint(vararg hints: String) {
        val previous = trailingError() ?: return
        val description = previous.errorMessage ?: return
        val replacement = previous.precede()
        previous.drop()
        replacement.report(description, *hints)
    }

    fun unexpected(vararg hints: String) {
        trimErrors()
        val kind = delegate.tokenType
        val diagnostic = if (kind == Kind.ERROR) lexicalError(originalText, currentOffset, rawTokenTypeStart(1))
        else renderDiagnostic("unexpected ${kind?.description() ?: "end of tokens"}", hints.asList())
        val marker = mark()
        if (kind == Kind.RAW_DELIM) rawTokens() else if (kind != null) advanceLexer()
        marker.error(diagnostic)
        if (kind == null) {
            // An atomic expression (e.g. #context) consumes the end token.
            marker.setCustomEdgeTokenBinders(WhitespacesBinders.DEFAULT_LEFT_BINDER, null)
            flushTrivia()
        }
    }

    inline fun nested(body: () -> Unit) {
        if (depth >= MAX_DEPTH) return depthError()
        depth++
        try {
            body()
        } finally {
            depth--
        }
    }

    fun depthError(stop: TokenSet? = null) {
        balanced = false
        val marker = mark()
        var balance = 0
        withNewlineMode(AtNewline.Continue) {
            while (!eof()) {
                when (tokenType) {
                    Kind.LEFT_BRACKET, Kind.LEFT_BRACE, Kind.LEFT_PAREN -> balance++
                    Kind.RIGHT_BRACKET, Kind.RIGHT_BRACE, Kind.RIGHT_PAREN -> if (balance > 0) balance--
                }
                if (at(Kind.RAW_DELIM)) rawTokens() else advanceLexer()
                if (balance == 0 && (stop == null || at(stop))) break
            }
        }
        marker.report("maximum parsing depth exceeded")
    }
}

private object MissingOperand : WhitespacesAndCommentsBinder {
    override fun isRecursive() = true
    override fun getEdgePosition(
        tokens: List<IElementType>,
        atStreamEdge: Boolean,
        getter: WhitespacesAndCommentsBinder.TokenTextGetter,
    ) = (tokens.size - 1).coerceAtLeast(0)
}

internal class Delimiter(val start: PsiBuilder.Marker, val end: PsiBuilder.Marker)

internal fun PsiBuilder.Marker.wrap(kind: IElementType): PsiBuilder.Marker {
    done(kind)
    return precede()
}

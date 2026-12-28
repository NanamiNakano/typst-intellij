package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.ASTNode
import com.intellij.lang.LightPsiParser
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.lang.impl.PsiBuilderAdapter
import com.intellij.lang.parser.GeneratedParserUtilBase.consumeTokenFast
import com.intellij.lang.parser.GeneratedParserUtilBase.nextTokenIsFast
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.isIndented
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal object SyntaxParser : PsiParser, LightPsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        parseLight(root, builder)
        return builder.treeBuilt
    }

    override fun parseLight(root: IElementType, builder: PsiBuilder) {
        // Skip trivia without letting PsiBuilder replace Space and Parbreak with WHITE_SPACE.
        builder.enforceCommentTokens(TRIVIA)
        val file = builder.mark()
        Parser(builder).markup(atStart = true, wrapTrivia = true, topLevel = true)
        file.done(root)
    }
}

internal class Parser(builder: PsiBuilder) : PsiBuilderAdapter(builder) {
    var depth = 0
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
        if (kind == Kind.IDENT && at(KEYWORD)) unexpected("Expected identifier")
        else expected(kind.toString())
        return false
    }

    fun expected(thing: String) {
        if (at(Kind.ERROR)) unexpected("Expected $thing") else error("Expected $thing")
    }

    fun unexpected(message: String = "Unexpected ${delegate.tokenType ?: "end of input"}") {
        if (delegate.eof()) return error(message)
        val marker = mark()
        if (delegate.tokenType == Kind.RAW_DELIM) raw() else advanceLexer()
        marker.error(message)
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
        if (eof()) return error("Maximum parsing depth exceeded")
        val marker = mark()
        var balance = 0
        do {
            when (tokenType) {
                Kind.LEFT_BRACKET, Kind.LEFT_BRACE, Kind.LEFT_PAREN -> balance++
                Kind.RIGHT_BRACKET, Kind.RIGHT_BRACE, Kind.RIGHT_PAREN -> if (balance > 0) balance--
            }
            advanceLexer()
        } while (!eof() && (balance > 0 || stop != null && !at(stop)))
        marker.error("Maximum parsing depth exceeded")
    }
}

internal fun PsiBuilder.Marker.wrap(kind: IElementType): PsiBuilder.Marker {
    done(kind)
    return precede()
}

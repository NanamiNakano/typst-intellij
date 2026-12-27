package dev.thynanami.idea.typst.psi

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal const val MAX_DEPTH = 256

internal val WHITESPACE: TokenSet = TokenSet.create(Kind.SPACE, Kind.PARBREAK)
internal val COMMENTS: TokenSet = TokenSet.create(Kind.LINE_COMMENT, Kind.BLOCK_COMMENT, Kind.SHEBANG)
internal val STRINGS: TokenSet = TokenSet.create(Kind.STR)
internal val TRIVIA = TokenSet.orSet(WHITESPACE, COMMENTS)

// An unmatched ')' or '}' may already have been re-lexed as markup text.
internal val CODE_END = TokenSet.create(Kind.RIGHT_BRACE, Kind.RIGHT_BRACKET, Kind.RIGHT_PAREN, Kind.TEXT)
internal fun IElementType?.isTerminator() = this == null || this == Kind.SEMICOLON || CODE_END.contains(this)

internal val STMT = TokenSet.create(Kind.LET, Kind.SET, Kind.SHOW, Kind.IMPORT, Kind.INCLUDE, Kind.RETURN)
internal val LITERAL = TokenSet.create(
    Kind.IDENT, Kind.NONE, Kind.AUTO, Kind.INT, Kind.FLOAT, Kind.BOOL, Kind.NUMERIC, Kind.STR, Kind.LABEL,
)
internal val KEYWORD = TokenSet.create(
    Kind.NOT, Kind.AND, Kind.OR, Kind.NONE, Kind.AUTO, Kind.LET, Kind.SET, Kind.SHOW, Kind.CONTEXT, Kind.IF, Kind.ELSE, Kind.FOR,
    Kind.IN, Kind.WHILE, Kind.BREAK, Kind.CONTINUE, Kind.RETURN, Kind.IMPORT, Kind.INCLUDE, Kind.AS,
)
internal val ATOMIC_CODE_EXPR = TokenSet.orSet(
    LITERAL,
    TokenSet.create(
        Kind.LEFT_BRACE, Kind.LEFT_BRACKET, Kind.LEFT_PAREN, Kind.DOLLAR, Kind.LET, Kind.SET, Kind.SHOW, Kind.CONTEXT,
        Kind.IF, Kind.WHILE, Kind.FOR, Kind.IMPORT, Kind.INCLUDE, Kind.BREAK, Kind.CONTINUE, Kind.RETURN,
        Kind.RAW, Kind.RAW_DELIM,
    ),
)
internal val BINARY_OP = TokenSet.create(
    Kind.PLUS, Kind.MINUS, Kind.STAR, Kind.SLASH, Kind.EQ_EQ, Kind.EXCL_EQ, Kind.LT, Kind.LT_EQ, Kind.GT, Kind.GT_EQ,
    Kind.IN, Kind.AND, Kind.OR, Kind.EQ, Kind.PLUS_EQ, Kind.HYPH_EQ, Kind.STAR_EQ, Kind.SLASH_EQ,
)
internal val UNARY_OP = TokenSet.create(Kind.PLUS, Kind.MINUS, Kind.NOT)
internal val PATTERN = TokenSet.orSet(ATOMIC_CODE_EXPR, TokenSet.create(Kind.UNDERSCORE))
internal val CODE_EXPR = TokenSet.orSet(PATTERN, UNARY_OP)

internal enum class AtNewline {
    Continue, Stop, ContextualContinue, StopParBreak, RequireColumn;

    inline fun stopAt(kind: IElementType, parbreak: Boolean, indented: () -> Boolean) = when (this) {
        Continue -> false
        Stop -> true
        ContextualContinue -> kind != Kind.ELSE && kind != Kind.DOT
        StopParBreak -> parbreak
        RequireColumn -> !indented()
    }
}

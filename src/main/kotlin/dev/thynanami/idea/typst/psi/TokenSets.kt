package dev.thynanami.idea.typst.psi

import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal val WHITESPACE: TokenSet = TokenSet.create(Kind.SPACE, Kind.PARBREAK)
internal val COMMENTS: TokenSet = TokenSet.create(Kind.LINE_COMMENT, Kind.BLOCK_COMMENT, Kind.SHEBANG)
internal val STRINGS: TokenSet = TokenSet.create(Kind.STR)
internal val TRIVIA = TokenSet.orSet(WHITESPACE, COMMENTS)

// An unmatched ')' or '}' may already have been re-lexed as markup text.
internal val CODE_END = TokenSet.create(Kind.RIGHT_BRACE, Kind.RIGHT_BRACKET, Kind.RIGHT_PAREN, Kind.TEXT)

internal val LITERAL = TokenSet.create(
    Kind.IDENT, Kind.NONE, Kind.AUTO, Kind.INT, Kind.FLOAT, Kind.BOOL, Kind.NUMERIC, Kind.STR, Kind.LABEL,
)
internal val KEYWORD = TokenSet.create(
    Kind.NOT, Kind.AND, Kind.OR, Kind.NONE, Kind.AUTO, Kind.LET, Kind.SET, Kind.SHOW, Kind.CONTEXT, Kind.IF, Kind.ELSE, Kind.FOR,
    Kind.IN, Kind.WHILE, Kind.BREAK, Kind.CONTINUE, Kind.RETURN, Kind.IMPORT, Kind.INCLUDE, Kind.AS,
)

// crates/typst-syntax/src/set.rs
internal val STATEMENT = TokenSet.create(Kind.LET, Kind.SET, Kind.SHOW, Kind.IMPORT, Kind.INCLUDE, Kind.RETURN)

internal val MATH_EXPRESSION = TokenSet.create(
    Kind.HASH, Kind.MATH_IDENT, Kind.MATH_FIELD_ACCESS, Kind.DOT, Kind.COMMA, Kind.SEMICOLON,
    Kind.LEFT_BRACE, Kind.RIGHT_BRACE, Kind.LEFT_PAREN, Kind.RIGHT_PAREN, Kind.MATH_TEXT, Kind.MATH_SHORTHAND,
    Kind.LINEBREAK, Kind.MATH_ALIGN_POINT, Kind.MATH_PRIMES, Kind.ESCAPE, Kind.STR, Kind.ROOT, Kind.BANG,
)

internal val ATOMIC_CODE_EXPRESSION = TokenSet.orSet(
    LITERAL,
    TokenSet.create(
        Kind.LEFT_BRACE, Kind.LEFT_BRACKET, Kind.LEFT_PAREN, Kind.DOLLAR, Kind.LET, Kind.SET, Kind.SHOW, Kind.CONTEXT,
        Kind.IF, Kind.WHILE, Kind.FOR, Kind.IMPORT, Kind.INCLUDE, Kind.BREAK, Kind.CONTINUE, Kind.RETURN,
        Kind.RAW, Kind.RAW_DELIM,
    ),
)

internal val UNARY_OPERATOR = TokenSet.create(Kind.PLUS, Kind.MINUS, Kind.NOT)
internal val BINARY_OPERATOR = TokenSet.create(
    Kind.PLUS, Kind.MINUS, Kind.STAR, Kind.SLASH, Kind.EQ_EQ, Kind.EXCL_EQ, Kind.LT, Kind.LT_EQ, Kind.GT, Kind.GT_EQ,
    Kind.IN, Kind.AND, Kind.OR, Kind.EQ, Kind.PLUS_EQ, Kind.HYPH_EQ, Kind.STAR_EQ, Kind.SLASH_EQ,
)

internal val CODE_EXPRESSION = TokenSet.orSet(ATOMIC_CODE_EXPRESSION, UNARY_OPERATOR, TokenSet.create(Kind.UNDERSCORE))
internal val ARRAY_OR_DICTIONARY_ITEM = TokenSet.orSet(CODE_EXPRESSION, TokenSet.create(Kind.DOTS))
internal val ARGUMENT = ARRAY_OR_DICTIONARY_ITEM

internal val PATTERN_LEAF = ATOMIC_CODE_EXPRESSION
internal val PATTERN = TokenSet.orSet(PATTERN_LEAF, TokenSet.create(Kind.UNDERSCORE))
internal val PARAMETER = TokenSet.orSet(PATTERN, TokenSet.create(Kind.DOTS))
internal val DESTRUCTURING_ITEM = PARAMETER

package dev.thynanami.idea.typst.highlighting

import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.CodeInsightColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.SingleLazyInstanceSyntaxHighlighterFactory
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.BINARY_OPERATOR
import dev.thynanami.idea.typst.psi.COMMENTS
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.lexer.FUNCTION
import dev.thynanami.idea.typst.psi.lexer.INTERPOLATED
import dev.thynanami.idea.typst.psi.lexer.PUNCTUATION
import dev.thynanami.idea.typst.psi.lexer.TypstLexer
import com.intellij.ide.highlighter.custom.CustomHighlighterColors as Custom
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors as Defaults
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal enum class Tag(val displayName: String, fallback: TextAttributesKey? = null) {
    Comment("Comment", Defaults.LINE_COMMENT),
    Punctuation("Punctuation", Custom.CUSTOM_KEYWORD3_ATTRIBUTES),
    Escape("Escape or shorthand", Defaults.VALID_STRING_ESCAPE),
    Strong("Markup//Strong"),
    Emph("Markup//Emphasis"),
    Link("Markup//Link", CodeInsightColors.HYPERLINK_ATTRIBUTES),
    Raw("Markup//Raw text", Defaults.STRING),
    Label("Markup//Label", Defaults.METADATA),
    Ref("Markup//Reference", CodeInsightColors.FOLLOWED_HYPERLINK_ATTRIBUTES),
    Heading("Markup//Heading", Defaults.CONSTANT),
    ListMarker("Markup//List marker", Defaults.KEYWORD),
    ListTerm("Markup//List term", Heading.key),
    MathDelimiter("Math//Equation delimiter", Custom.CUSTOM_KEYWORD4_ATTRIBUTES),
    MathOperator("Math//Operator", Defaults.KEYWORD),
    MathGroupingParens("Math//Grouping parentheses", Custom.CUSTOM_KEYWORD3_ATTRIBUTES),
    Keyword("Code//Keyword", Defaults.KEYWORD),
    Operator("Code//Operator", Custom.CUSTOM_KEYWORD2_ATTRIBUTES),
    Number("Code//Number", Defaults.NUMBER),
    String("Code//String", Defaults.STRING),
    Function("Code//Function", Defaults.FUNCTION_DECLARATION),
    Interpolated("Code//Interpolated variable", Defaults.CONSTANT),
    Error("Syntax error", HighlighterColors.BAD_CHARACTER);

    val key: TextAttributesKey = TextAttributesKey.createTextAttributesKey("TYPST.$name", fallback)
    val keys = arrayOf(key)
}

class TypstSyntaxHighlighterFactory : SingleLazyInstanceSyntaxHighlighterFactory() {
    override fun createHighlighter() = TypstSyntaxHighlighter()
}

class TypstSyntaxHighlighter : SyntaxHighlighterBase() {
    override fun getHighlightingLexer() = TypstLexer(highlighting = true)

    override fun getTokenHighlights(tokenType: IElementType) =
        tokenTag(tokenType)?.keys ?: TextAttributesKey.EMPTY_ARRAY
}

internal fun tokenTag(kind: IElementType): Tag? = when (kind) {
    in COMMENTS -> Tag.Comment
    PUNCTUATION -> Tag.Punctuation
    FUNCTION -> Tag.Function
    INTERPOLATED, Kind.MATH_IDENT -> Tag.Interpolated
    Kind.ESCAPE, Kind.LINEBREAK, Kind.SHORTHAND -> Tag.Escape
    Kind.LINK -> Tag.Link
    Kind.LABEL -> Tag.Label
    Kind.DOLLAR -> Tag.MathDelimiter
    Kind.MATH_ALIGN_POINT, Kind.MATH_PRIMES, Kind.HAT, Kind.ROOT -> Tag.MathOperator
    Kind.BOOL, in KEYWORD -> Tag.Keyword
    in BINARY_OPERATOR if kind != Kind.STAR && kind != Kind.SLASH -> Tag.Operator
    Kind.DOTS, Kind.ARROW -> Tag.Operator
    Kind.INT, Kind.FLOAT, Kind.NUMERIC -> Tag.Number
    Kind.STR -> Tag.String
    Kind.ERROR -> Tag.Error
    else -> null
}

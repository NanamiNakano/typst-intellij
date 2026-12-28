package dev.thynanami.idea.typst.psi.lexer

import dev.thynanami.idea.typst.psi.renderDiagnostic

// PsiBuilder retains the token type and bounds. Only recover the diagnostic
// for an Error token when reporting it, so highlighting needs no side table.
internal fun lexicalError(text: CharSequence, start: Int, end: Int): String {
    fun error(message: String, vararg hints: String) = renderDiagnostic(message, hints.asList())

    when (text[start]) {
        '*' -> return error(
            "unexpected end of block comment",
            "consider escaping the `*` with a backslash or opening the block comment with `/*`",
        )
        '`' -> return error("unclosed raw text")
        '"' -> return error("unclosed string")
        '<' -> return error("unclosed label")
        '_' -> return error("expected identifier, found underscore")
        'h' -> return error("automatic links cannot contain unbalanced brackets, use the `link` function instead")
        '\\' if end - start > 1 -> {
            if (text[end - 1] != '}') return error("unclosed Unicode escape sequence")
            return error("invalid Unicode codepoint: ${text.subSequence(start + 3, end - 1)}")
        }
        in '0'..'9', '.' -> return text.numberError(start, end)
    }

    val token = text.subSequence(start, end).toString()
    val invalid = "the character `$token` is not valid in code"
    if (start > 0 && text[start - 1] == '#') {
        return error(
            invalid,
            "the preceding hash is causing this to parse in code mode",
            "try escaping the preceding hash: `\\#`",
        )
    }
    return when (token) {
        "#" -> error(invalid, "you are already in code mode", "try removing the `#`")
        "!" -> error(
            invalid,
            "in Typst, `not` is used for negation",
            "or did you mean to write `!=` for not-equal?",
        )
        "&&" -> error("`&&` is not valid in code", "in Typst, `and` is used for logical AND")
        "||" -> error("`||` is not valid in code", "in Typst, `or` is used for logical OR")
        "~=" -> error("`~=` is not valid in code", "in Typst, `!=` is used for not-equal")
        else -> error(invalid)
    }
}

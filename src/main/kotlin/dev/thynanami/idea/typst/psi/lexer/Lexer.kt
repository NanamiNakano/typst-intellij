package dev.thynanami.idea.typst.psi.lexer

import com.intellij.lexer.LexerBase
import com.intellij.psi.tree.IElementType
import com.intellij.util.text.CharSequenceSubSequence
import dev.thynanami.idea.typst.psi.hasNewlines
import dev.thynanami.idea.typst.psi.isNewline
import dev.thynanami.idea.typst.psi.isRustAlphanumeric
import dev.thynanami.idea.typst.psi.isRustNumeric
import dev.thynanami.idea.typst.psi.isRustWhitespace
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal const val MARKUP = 0
internal const val CODE = 1
internal const val MATH = 2

internal class SyntaxLexer : LexerBase() {
    private var buffer: CharSequence = ""
    private var start = 0
    private var cursor = 0
    private var mode = MARKUP
    private var kind: IElementType? = null
    private val end get() = buffer.length

    // An edit in a tentative URL or trimmed punctuation can change the preceding token.
    var lookaheadEnd = 0
        private set

    override fun getBufferSequence() = buffer
    override fun getBufferEnd() = end
    override fun getTokenStart() = start
    override fun getTokenEnd() = cursor
    override fun getTokenType() = kind
    override fun getState() = mode

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        // Character.codePointAt must not read past an incremental lexing range.
        this.buffer = if (endOffset == buffer.length) buffer else CharSequenceSubSequence(buffer, 0, endOffset)
        cursor = startOffset
        mode = initialState
        advance()
    }

    override fun advance() {
        start = cursor
        lookaheadEnd = start
        kind = if (start < end) next() else null
    }

    private fun peek(at: Int = cursor) = if (at < end) Character.codePointAt(buffer, at) else -1

    private fun eatIf(expected: Char): Boolean {
        if (cursor >= end || buffer[cursor] != expected) return false
        cursor++
        return true
    }

    private fun eatIf(expected: String): Boolean {
        if (!buffer.startsWith(expected, cursor)) return false
        cursor += expected.length
        return true
    }

    private fun next(): IElementType {
        val c = buffer[start]
        cursor += Character.charCount(peek())
        return when {
            isSpace(c) -> whitespace()
            c == '#' && start == 0 && eatIf('!') -> line(Kind.SHEBANG)
            c == '/' && eatIf('/') -> line(Kind.LINE_COMMENT)
            c == '/' && eatIf('*') -> blockComment()
            c == '*' && eatIf('/') -> Kind.ERROR
            c == '`' && mode != MATH -> raw()
            mode == MARKUP -> markup(c)
            mode == MATH -> math(c)
            else -> code(c)
        }
    }

    private fun isSpace(c: Char) = if (mode == MARKUP) {
        c == ' ' || c == '\t' || isNewline(c.code)
    } else isRustWhitespace(c.code)

    private fun whitespace(): IElementType {
        while (cursor < end && isSpace(buffer[cursor])) cursor++
        return if (mode == MARKUP && buffer.hasNewlines(start, cursor, 2)) Kind.PARBREAK else Kind.SPACE
    }

    private fun line(kind: IElementType): IElementType {
        while (cursor < end && !isNewline(buffer[cursor].code)) cursor++
        return kind
    }

    private fun blockComment(): IElementType {
        var depth = 1
        while (cursor < end && depth > 0) {
            when (buffer[cursor++]) {
                '/' if eatIf('*') -> depth++
                '*' if eatIf('/') -> depth--
            }
        }
        return Kind.BLOCK_COMMENT
    }

    private fun raw(): IElementType {
        while (cursor < end && buffer[cursor] == '`') cursor++
        val backticks = cursor - start
        if (backticks == 2) return Kind.RAW
        var found = 0
        while (cursor < end) {
            found = if (buffer[cursor++] == '`') found + 1 else 0
            if (found == backticks) return Kind.RAW
        }
        return Kind.ERROR
    }

    private fun markup(c: Char): IElementType = when (c) {
        '\\' -> backslash()
        'h' if startsLink(start) -> link()
        '<' if isIdentifierContinue(peek()) -> label()
        '@' if isIdentifierContinue(peek()) -> referenceMarker()
        '.' if eatIf("..") -> Kind.SHORTHAND
        '-' if (eatIf("--") || eatIf('-') || eatIf('?') || isRustNumeric(peek())) -> Kind.SHORTHAND
        '*' if !inWord() -> Kind.STAR
        '_' if !inWord() -> Kind.UNDERSCORE
        '#' -> Kind.HASH
        '[' -> Kind.LEFT_BRACKET
        ']' -> Kind.RIGHT_BRACKET
        '\'', '"' -> Kind.SMART_QUOTE
        '$' -> Kind.DOLLAR
        '~' -> Kind.SHORTHAND
        ':' -> Kind.COLON
        '=' -> {
            while (cursor < end && buffer[cursor] == '=') cursor++
            if (buffer.spaceOrEnd(cursor, end)) Kind.HEADING_MARKER else text()
        }
        '-' if buffer.spaceOrEnd(cursor, end) -> Kind.LIST_MARKER
        '+' if buffer.spaceOrEnd(cursor, end) -> Kind.ENUM_MARKER
        '/' if buffer.spaceOrEnd(cursor, end) -> Kind.TERM_MARKER
        in '0'..'9' -> numbering()
        else -> text()
    }

    private fun inWord() = start > 0 && isWordy(Character.codePointBefore(buffer, start)) && isWordy(peek())

    private fun backslash(): IElementType {
        if (eatIf("u{")) {
            val digits = cursor
            while (cursor < end && buffer[cursor].isAsciiAlphanumeric()) cursor++
            if (!eatIf('}')) return Kind.ERROR
            val codePoint = try {
                Integer.parseInt(buffer, digits, cursor - 1, 16)
            } catch (_: NumberFormatException) {
                return Kind.ERROR
            }
            return if (Character.isValidCodePoint(codePoint) && codePoint !in 0xD800..0xDFFF) Kind.ESCAPE
            else Kind.ERROR
        }
        if (cursor == end || isRustWhitespace(peek())) return Kind.LINEBREAK
        cursor += Character.charCount(peek())
        return Kind.ESCAPE
    }

    private fun startsLink(at: Int): Boolean {
        val afterScheme = when {
            buffer.startsWith("http:", at) -> at + 5
            buffer.startsWith("https:", at) -> at + 6
            else -> return false
        }
        lookaheadEnd = minOf(end, afterScheme + 2)
        return buffer.startsWith("//", afterScheme)
    }

    private fun link(): IElementType {
        val brackets = ArrayDeque<Char>()
        while (cursor < end) {
            when (val c = buffer[cursor]) {
                '(' -> brackets.addLast(')')
                '[' -> brackets.addLast(']')
                ')', ']' -> if (brackets.removeLastOrNull() != c) break
                else -> if (!c.isAsciiAlphanumeric() && c !in "!#$%&*+,-./:;=?@_~'") break
            }
            cursor++
        }
        lookaheadEnd = cursor
        while (buffer[cursor - 1] in "!,.:;?'") cursor--
        return if (brackets.isEmpty()) Kind.LINK else Kind.ERROR
    }

    private fun numbering(): IElementType {
        while (cursor < end && buffer[cursor] in '0'..'9') cursor++
        if (eatIf('.') && buffer.spaceOrEnd(cursor, end)) {
            try {
                java.lang.Long.parseUnsignedLong(buffer, start, cursor - 1, 10)
                return Kind.ENUM_MARKER
            } catch (_: NumberFormatException) {
                // An out-of-range list number remains plain text.
            }
        }
        return text()
    }

    private fun referenceMarker(): IElementType {
        cursor = buffer.labelEnd(cursor, end)
        lookaheadEnd = cursor
        while (buffer[cursor - 1] in ".:") cursor--
        return Kind.REF_MARKER
    }

    private fun label(): IElementType {
        cursor = buffer.labelEnd(cursor, end)
        return if (eatIf('>')) Kind.LABEL else Kind.ERROR
    }

    private fun text(): IElementType {
        while (cursor < end) {
            when (val c = buffer[cursor]) {
                ' ' -> if (!isRustAlphanumeric(peek(cursor + 1))) break
                '/' -> if (buffer.startsWith("//", cursor) || buffer.startsWith("/*", cursor)) break
                '-' -> if (buffer.startsWith("--", cursor) || buffer.startsWith("-?", cursor)) break
                '.' -> if (buffer.startsWith("...", cursor)) break
                'h' -> if (startsLink(cursor)) break
                '@' -> if (isValidInLabelLiteral(peek(cursor + 1))) break
                '\\', '[', ']', '~', '\'', '"', '*', '_', ':', '`', '$', '<', '>', '#' -> break
                else -> if (isRustWhitespace(c.code)) break
            }
            cursor++
        }
        return Kind.TEXT
    }

    private fun code(c: Char): IElementType = when (c) {
        '<' if isIdentifierContinue(peek()) -> label()
        in '0'..'9' -> number(c)
        '.' if cursor < end && buffer[cursor] in '0'..'9' -> number(c)
        '"' -> string()
        '=' if eatIf('=') -> Kind.EQ_EQ
        '!' if eatIf('=') -> Kind.EXCL_EQ
        '<' if eatIf('=') -> Kind.LT_EQ
        '>' if eatIf('=') -> Kind.GT_EQ
        '+' if eatIf('=') -> Kind.PLUS_EQ
        '-', '−' -> if (eatIf('=')) Kind.HYPH_EQ else Kind.MINUS
        '*' if eatIf('=') -> Kind.STAR_EQ
        '/' if eatIf('=') -> Kind.SLASH_EQ
        '.' if eatIf('.') -> Kind.DOTS
        '=' if eatIf('>') -> Kind.ARROW
        '{' -> Kind.LEFT_BRACE
        '}' -> Kind.RIGHT_BRACE
        '[' -> Kind.LEFT_BRACKET
        ']' -> Kind.RIGHT_BRACKET
        '(' -> Kind.LEFT_PAREN
        ')' -> Kind.RIGHT_PAREN
        '$' -> Kind.DOLLAR
        ',' -> Kind.COMMA
        ';' -> Kind.SEMICOLON
        ':' -> Kind.COLON
        '.' -> Kind.DOT
        '+' -> Kind.PLUS
        '*' -> Kind.STAR
        '/' -> Kind.SLASH
        '=' -> Kind.EQ
        '<' -> Kind.LT
        '>' -> Kind.GT
        else -> if (isIdentifierStart(peek(start))) identifier() else invalidCharacterInCode(c)
    }

    private fun invalidCharacterInCode(c: Char): IElementType {
        if (start == 0 || buffer[start - 1] != '#') {
            when (c) {
                '&', '|' -> eatIf(c)
                '~' -> eatIf('=')
            }
        }
        return Kind.ERROR
    }

    private fun identifier(): IElementType {
        cursor = buffer.identifierEnd(cursor, end)
        if (cursor == start + 1) return if (buffer[start] == '_') Kind.UNDERSCORE else Kind.IDENT
        if (start > 0 && buffer[start - 1] == '@') return Kind.IDENT
        if (start > 0 && buffer[start - 1] == '.' && (start == 1 || buffer[start - 2] != '.')) return Kind.IDENT
        if (cursor - start > "continue".length) return Kind.IDENT
        return when (buffer.subSequence(start, cursor).toString()) {
            "none" -> Kind.NONE
            "auto" -> Kind.AUTO
            "true", "false" -> Kind.BOOL
            "not" -> Kind.NOT
            "and" -> Kind.AND
            "or" -> Kind.OR
            "let" -> Kind.LET
            "set" -> Kind.SET
            "show" -> Kind.SHOW
            "context" -> Kind.CONTEXT
            "if" -> Kind.IF
            "else" -> Kind.ELSE
            "for" -> Kind.FOR
            "in" -> Kind.IN
            "while" -> Kind.WHILE
            "break" -> Kind.BREAK
            "continue" -> Kind.CONTINUE
            "return" -> Kind.RETURN
            "import" -> Kind.IMPORT
            "include" -> Kind.INCLUDE
            "as" -> Kind.AS
            else -> Kind.IDENT
        }
    }

    private fun number(first: Char): IElementType {
        val base = when (first) {
            '0' if eatIf('b') -> 2
            '0' if eatIf('o') -> 8
            '0' if eatIf('x') -> 16
            else -> 10
        }
        if (base == 16) {
            while (cursor < end && buffer[cursor].isAsciiAlphanumeric()) cursor++
        } else {
            while (cursor < end && buffer[cursor] in '0'..'9') cursor++
        }

        var float = first == '.'
        var valid = true
        if (base == 10) {
            if (!float && cursor < end && buffer[cursor] == '.' &&
                !buffer.startsWith("..", cursor) && !isIdentifierStart(peek(cursor + 1))
            ) {
                cursor++
                float = true
                while (cursor < end && buffer[cursor] in '0'..'9') cursor++
            }
            if (!buffer.startsWith("em", cursor) && (eatIf('e') || eatIf('E'))) {
                float = true
                if (!eatIf('+')) eatIf('-')
                val digits = cursor
                while (cursor < end && buffer[cursor] in '0'..'9') cursor++
                valid = cursor > digits
            }
        }

        val suffix = cursor
        while (cursor < end && (buffer[cursor].isAsciiAlphanumeric() || buffer[cursor] == '%')) cursor++
        if (!valid) return Kind.ERROR
        if (cursor != suffix) {
            if (base != 10 || cursor - suffix > 3) return Kind.ERROR
            return when (buffer.subSequence(suffix, cursor).toString()) {
                "pt", "mm", "cm", "in", "deg", "rad", "em", "fr", "%" -> Kind.NUMERIC
                else -> Kind.ERROR
            }
        }
        if (float) return Kind.FLOAT
        if (base == 10 && cursor - start < 19) return Kind.INT
        return try {
            java.lang.Long.parseLong(buffer, if (base == 10) start else start + 2, cursor, base)
            Kind.INT
        } catch (_: NumberFormatException) {
            if (base == 10) Kind.FLOAT else Kind.ERROR
        }
    }

    private fun string(): IElementType {
        while (cursor < end) {
            when (buffer[cursor++]) {
                '"' -> return Kind.STR
                '\\' -> if (cursor < end) cursor++
            }
        }
        return Kind.ERROR
    }

    private fun math(c: Char): IElementType {
        val shorthand = MATH_SHORTHANDS[c]?.firstOrNull { buffer.startsWith(it, start) }
        if (shorthand != null) {
            cursor = start + shorthand.length
            // mathDelimiter restores [| and |] to MathShorthand after grouping.
            return when (shorthand) {
                "[|" -> Kind.LEFT_BRACE
                "|]" -> Kind.RIGHT_BRACE
                else -> Kind.MATH_SHORTHAND
            }
        }
        return when (c) {
            '\\' -> backslash()
            '"' -> string()
            '.' -> Kind.DOT
            ',' -> Kind.COMMA
            ';' -> Kind.SEMICOLON
            '#' -> Kind.HASH
            '_' -> Kind.UNDERSCORE
            '$' -> Kind.DOLLAR
            '/' -> Kind.SLASH
            '^' -> Kind.HAT
            '&' -> Kind.MATH_ALIGN_POINT
            '√', '∛', '∜' -> Kind.ROOT
            '!' -> Kind.BANG
            '\'' -> {
                while (cursor < end && buffer[cursor] == '\'') cursor++
                Kind.MATH_PRIMES
            }
            '(' -> Kind.LEFT_PAREN
            ')' -> Kind.RIGHT_PAREN
            in MATH_OPEN -> Kind.LEFT_BRACE
            in MATH_CLOSE -> Kind.RIGHT_BRACE
            else -> mathText()
        }
    }

    private fun mathText(): IElementType {
        val codePoint = peek(start)
        if (isMathIdentifierStart(codePoint) && isMathIdentifierContinue(peek())) {
            cursor = buffer.mathIdentifierEnd(cursor, end)
            return if (isSingleMathGrapheme(buffer, start, cursor)) Kind.MATH_TEXT else Kind.MATH_IDENT
        }
        cursor = if (isRustNumeric(codePoint)) buffer.mathNumberEnd(cursor, end)
        else nextGraphemeEnd(buffer, start, end)
        return Kind.MATH_TEXT
    }
}

// typst-syntax 0.15.1, ast::MathShorthand::LIST
private val MATH_SHORTHANDS = listOf(
    "->", "-->", "|->", ">->", "->>", "<-", "<--", "<-<", "<<-", "<->", "<-->",
    "=>", "|=>", "==>", "<==", "<=>", "<==>", "~>", "~~>", "<~", "<~~",
    "!=", ":=", "::=", "=:", "<<", "<<<", ">>", ">>>", "<=", ">=",
    "...", "-", "*", "~", "||", "[|", "|]",
).sortedByDescending { it.length }.groupBy { it.first() }

// default_math_class, excluding parentheses used for calls.
private const val MATH_OPEN = "[{⌈⌊⌜⌞⎰❲⟅⟦⟨⟪⟬⟮⦃⦅⦇⦉⦋⦍⦏⦑⦓⦕⦗⧘⧚⧼"
private const val MATH_CLOSE = "]}⌉⌋⌝⌟⎱❳⟆⟧⟩⟫⟭⟯⦄⦆⦈⦊⦌⦎⦐⦒⦔⦖⦘⧙⧛⧽"

private fun Char.isAsciiAlphanumeric() = this in '0'..'9' || this in 'A'..'Z' || this in 'a'..'z'

package dev.thynanami.idea.typst.psi.parser

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.MATH_EXPRESSION
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.isMathAlphabetic
import dev.thynanami.idea.typst.psi.isRustAlphabetic
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

// Trailing trivia can be re-lexed as markup text after an unclosed equation.
private val EQUATION_END = TokenSet.create(Kind.DOLLAR, Kind.TEXT)
private val DELIMITED_END = TokenSet.create(Kind.DOLLAR, Kind.TEXT, Kind.RIGHT_BRACE, Kind.RIGHT_PAREN)
private val ARGUMENTS_END = TokenSet.create(Kind.DOLLAR, Kind.TEXT, Kind.RIGHT_PAREN)
private val ARGUMENT_END = TokenSet.create(Kind.DOLLAR, Kind.TEXT, Kind.RIGHT_PAREN, Kind.COMMA, Kind.SEMICOLON)
private val SCRIPTS = TokenSet.create(Kind.HAT, Kind.UNDERSCORE)

internal fun Parser.equation() {
    val equation = mark()
    withNewlineMode(AtNewline.Continue) {
        val open = openDelimiter()
        val math = mark()
        mathExpressions(EQUATION_END)
        math.done(Kind.MATH)
        closeDelimiter(open, Kind.DOLLAR)
    }
    equation.done(Kind.EQUATION)
}

private fun Parser.mathExpressions(stop: TokenSet): Int {
    if (depth >= MAX_DEPTH) {
        depthError(stop)
        return 1
    }
    var count = 0
    while (!eof() && !at(stop)) {
        if (at(MATH_EXPRESSION)) mathExpression() else unexpected()
        count++
    }
    return count
}

private const val FRACTION_PRECEDENCE = 1
private const val ATTACHMENT_PRECEDENCE = 2
private const val ROOT_PRECEDENCE = 2
private const val FUNCTION_PRECEDENCE = 2

private fun Parser.mathExpression(minimumPrecedence: Int = 0, stop: IElementType? = null) {
    nested {
        var expression = mark()
        var continuable = false
        when (tokenType) {
            Kind.HASH -> embeddedCodeExpression()
            Kind.MATH_IDENT, Kind.MATH_FIELD_ACCESS -> {
                advanceLexer()
                while (directlyAt(Kind.DOT) && rawLookup(1) == Kind.MATH_IDENT) {
                    advanceLexer()
                    advanceLexer()
                    expression = expression.wrap(Kind.MATH_FIELD_ACCESS)
                }
                if (FUNCTION_PRECEDENCE >= minimumPrecedence && directlyAt(Kind.LEFT_PAREN)) {
                    mathArguments()
                    expression = expression.wrap(Kind.MATH_CALL)
                } else {
                    continuable = true
                }
            }
            Kind.LEFT_BRACE, Kind.LEFT_PAREN -> mathDelimited(minimumPrecedence, stop)
            Kind.RIGHT_BRACE, Kind.RIGHT_PAREN -> mathDelimiter()
            Kind.DOT, Kind.BANG, Kind.COMMA, Kind.SEMICOLON -> convertAndEat(Kind.MATH_TEXT)
            Kind.MATH_TEXT -> {
                continuable = mathAlphabetic()
                advanceLexer()
            }
            Kind.LINEBREAK, Kind.MATH_ALIGN_POINT, Kind.MATH_SHORTHAND -> advanceLexer()
            Kind.MATH_PRIMES, Kind.ESCAPE, Kind.STR -> {
                continuable = true
                advanceLexer()
            }
            Kind.ROOT -> {
                advanceLexer()
                mathExpression(ROOT_PRECEDENCE)
                expression = expression.wrap(Kind.MATH_ROOT)
            }
            else -> expected("expression", operand = expression)
        }

        if (continuable && FUNCTION_PRECEDENCE >= minimumPrecedence &&
            (directlyAt(Kind.LEFT_BRACE) || directlyAt(Kind.LEFT_PAREN))
        ) {
            mathDelimited(implicit = true)
            expression = expression.wrap(Kind.MATH)
        }

        while (!eof() && tokenType != stop) {
            when {
                directlyAt(Kind.BANG) -> {
                    convertAndEat(Kind.MATH_TEXT)
                    expression = expression.wrap(Kind.MATH)
                }
                FRACTION_PRECEDENCE >= minimumPrecedence && eatIf(Kind.SLASH) -> {
                    mathExpression(FRACTION_PRECEDENCE + 1)
                    expression = expression.wrap(Kind.MATH_FRAC)
                }
                ATTACHMENT_PRECEDENCE >= minimumPrecedence && (at(SCRIPTS) || directlyAt(Kind.MATH_PRIMES)) -> {
                    eatIf(Kind.MATH_PRIMES)
                    // In a^b'_c the prime belongs to b and the subscript to a.
                    if (tokenType != stop && at(SCRIPTS)) {
                        val otherScript = if (at(Kind.HAT)) Kind.UNDERSCORE else Kind.HAT
                        advanceLexer()
                        mathExpression(ATTACHMENT_PRECEDENCE, otherScript)
                        if (eatIf(otherScript)) mathExpression(ATTACHMENT_PRECEDENCE)
                    }
                    expression = expression.wrap(Kind.MATH_ATTACH)
                }
                else -> break
            }
        }
        expression.drop()
    }
}

private fun Parser.mathAlphabetic(): Boolean {
    val first = currentOffset
    val last = rawTokenTypeStart(1)
    var i = first
    while (i < last) {
        val codePoint = Character.codePointAt(originalText, i)
        val next = i + Character.charCount(codePoint)
        if (!isRustAlphabetic(codePoint)) return i == first && next == last && isMathAlphabetic(codePoint)
        i = next
    }
    return true
}

private fun Parser.mathDelimiter() {
    val kind = when (tokenText) {
        "[|", "|]" -> Kind.MATH_SHORTHAND
        else -> Kind.MATH_TEXT
    }
    convertAndEat(kind)
}

private fun Parser.mathDelimited(minimumPrecedence: Int = 0, stop: IElementType? = null, implicit: Boolean = false) {
    val group = mark()
    // Dropping the collapsed marker restores LeftParen without reparsing the body.
    val open = if (at(Kind.LEFT_PAREN) && !implicit) {
        val parenthesis = mark()
        advanceLexer()
        parenthesis.collapse(Kind.MATH_TEXT)
        parenthesis
    } else {
        mathDelimiter()
        null
    }
    val body = mark()
    mathExpressions(DELIMITED_END)
    if (!at(Kind.RIGHT_BRACE) && !at(Kind.RIGHT_PAREN)) {
        body.drop()
        group.done(Kind.MATH)
        return
    }
    body.done(Kind.MATH)
    if (open != null && at(Kind.RIGHT_PAREN) && shouldDropParentheses(minimumPrecedence, stop)) {
        open.drop()
        advanceLexer()
        group.done(Kind.MATH)
    } else {
        mathDelimiter()
        group.done(Kind.MATH_DELIMITED)
    }
}

// √(x) drops the delimiters, but √(x)! keeps them because ! binds first.
private fun Parser.shouldDropParentheses(minimumPrecedence: Int, stop: IElementType?): Boolean {
    var i = 1
    while (TRIVIA.contains(rawLookup(i))) i++
    val next = rawLookup(i)
    if (next == Kind.SLASH) return true
    if (minimumPrecedence == 0) return false
    if (i == 1 && (next == Kind.BANG || next == Kind.MATH_PRIMES)) return false
    return next == stop || !SCRIPTS.contains(next)
}

private fun Parser.mathArguments() {
    val arguments = mark()
    val open = openDelimiter()
    val seen = HashSet<String>()
    while (!eof() && !at(ARGUMENTS_END)) {
        mathArgument(seen)
        if (!eof() && !at(ARGUMENTS_END) && !eatIf(Kind.COMMA) && !eatIf(Kind.SEMICOLON)) expected("comma or semicolon")
    }
    closeDelimiter(open, Kind.RIGHT_PAREN)
    arguments.done(Kind.MATH_ARGS)
}

private fun Parser.mathArgument(seen: MutableSet<String>) {
    val argument = mark()
    val kind = when {
        eatIf(Kind.DOTS) -> Kind.SPREAD
        at(Kind.IDENT) || at(Kind.ERROR) && rawLookup(1) == Kind.COLON -> {
            val name = tokenText!!
            if (at(Kind.IDENT) && !seen.add(name)) {
                val duplicate = mark()
                advanceLexer()
                duplicate.report("duplicate argument: $name")
            } else {
                expect(Kind.IDENT)
            }
            expect(Kind.COLON)
            Kind.NAMED
        }
        else -> null
    }

    val body = mark()
    val count = mathExpressions(ARGUMENT_END)
    if (count == 0 && kind == Kind.NAMED) expected("expression")
    if (count == 1) body.drop() else body.done(Kind.MATH)
    if (kind != null) argument.done(kind) else argument.drop()
}

package dev.thynanami.idea.typst.psi.parser

import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.isMathAlphabetic
import dev.thynanami.idea.typst.psi.isRustAlphabetic
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private val EQUATION_END = TokenSet.create(Kind.DOLLAR)
private val DELIMITED_END = TokenSet.create(Kind.DOLLAR, Kind.RIGHT_BRACE, Kind.RIGHT_PAREN)
private val ARGS_END = TokenSet.create(Kind.DOLLAR, Kind.RIGHT_PAREN)
private val ARG_END = TokenSet.create(Kind.DOLLAR, Kind.RIGHT_PAREN, Kind.COMMA, Kind.SEMICOLON)
private val SCRIPTS = TokenSet.create(Kind.HAT, Kind.UNDERSCORE)
private val MATH_EXPR = TokenSet.create(
    Kind.HASH, Kind.MATH_IDENT, Kind.DOT, Kind.COMMA, Kind.SEMICOLON, Kind.LEFT_BRACE, Kind.RIGHT_BRACE, Kind.LEFT_PAREN,
    Kind.RIGHT_PAREN, Kind.MATH_TEXT, Kind.MATH_SHORTHAND, Kind.LINEBREAK, Kind.MATH_ALIGN_POINT, Kind.MATH_PRIMES,
    Kind.ESCAPE, Kind.STR, Kind.ROOT, Kind.BANG,
)

internal fun Parser.equation() {
    val equation = mark()
    withNlMode(AtNewline.Continue) {
        advanceLexer()
        val math = mark()
        mathExprs(EQUATION_END)
        math.done(Kind.MATH)
        expect(Kind.DOLLAR)
    }
    equation.done(Kind.EQUATION)
}

private fun Parser.mathExprs(stop: TokenSet): Int {
    if (depth >= MAX_DEPTH) {
        depthError(stop)
        return 1
    }
    var count = 0
    while (!eof() && !at(stop)) {
        if (at(MATH_EXPR)) mathExprPrec() else unexpected()
        count++
    }
    return count
}

private const val FRAC_PREC = 1
private const val ATTACH_PREC = 2
private const val ROOT_PREC = 2
private const val FUNC_PREC = 2

private fun Parser.mathExprPrec(minPrec: Int = 0, stop: IElementType? = null) {
    nested {
        var m = mark()
        var continuable = false
        when (tokenType) {
            Kind.HASH -> embeddedCodeExpr()
            Kind.MATH_IDENT -> {
                advanceLexer()
                while (directlyAt(Kind.DOT) && rawLookup(1) == Kind.MATH_IDENT) {
                    advanceLexer()
                    advanceLexer()
                    m = m.wrap(Kind.MATH_FIELD_ACCESS)
                }
                if (FUNC_PREC >= minPrec && directlyAt(Kind.LEFT_PAREN)) {
                    mathArgs()
                    m = m.wrap(Kind.MATH_CALL)
                } else {
                    continuable = true
                }
            }
            Kind.LEFT_BRACE, Kind.LEFT_PAREN -> mathDelimited(minPrec, stop)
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
                mathExprPrec(ROOT_PREC)
                m = m.wrap(Kind.MATH_ROOT)
            }
            else -> expected("expression")
        }

        if (continuable && FUNC_PREC >= minPrec && (directlyAt(Kind.LEFT_BRACE) || directlyAt(Kind.LEFT_PAREN))) {
            mathDelimited(implicit = true)
            m = m.wrap(Kind.MATH)
        }

        while (!eof() && tokenType != stop) {
            when {
                directlyAt(Kind.BANG) -> {
                    convertAndEat(Kind.MATH_TEXT)
                    m = m.wrap(Kind.MATH)
                }
                FRAC_PREC >= minPrec && eatIf(Kind.SLASH) -> {
                    mathExprPrec(FRAC_PREC + 1)
                    m = m.wrap(Kind.MATH_FRAC)
                }
                ATTACH_PREC >= minPrec && (at(SCRIPTS) || directlyAt(Kind.MATH_PRIMES)) -> {
                    eatIf(Kind.MATH_PRIMES)
                    // In a^b'_c the prime belongs to b and the subscript to a.
                    if (tokenType != stop && at(SCRIPTS)) {
                        val other = if (at(Kind.HAT)) Kind.UNDERSCORE else Kind.HAT
                        advanceLexer()
                        mathExprPrec(ATTACH_PREC, other)
                        if (eatIf(other)) mathExprPrec(ATTACH_PREC)
                    }
                    m = m.wrap(Kind.MATH_ATTACH)
                }
                else -> break
            }
        }
        m.drop()
    }
}

private fun Parser.mathAlphabetic(): Boolean {
    val first = currentOffset
    val last = rawTokenTypeStart(1)
    var i = first
    while (i < last) {
        val c = Character.codePointAt(originalText, i)
        val next = i + Character.charCount(c)
        if (!isRustAlphabetic(c)) return i == first && next == last && isMathAlphabetic(c)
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

private fun Parser.mathDelimited(minPrec: Int = 0, stop: IElementType? = null, implicit: Boolean = false) {
    val group = mark()
    // Dropping the collapsed marker restores LeftParen without reparsing the body.
    val open = if (at(Kind.LEFT_PAREN) && !implicit) {
        val paren = mark()
        advanceLexer()
        paren.collapse(Kind.MATH_TEXT)
        paren
    } else {
        mathDelimiter()
        null
    }
    val body = mark()
    mathExprs(DELIMITED_END)
    if (!at(Kind.RIGHT_BRACE) && !at(Kind.RIGHT_PAREN)) {
        body.drop()
        group.done(Kind.MATH)
        return
    }
    body.done(Kind.MATH)
    if (open != null && at(Kind.RIGHT_PAREN) && mathUnparen(minPrec, stop)) {
        open.drop()
        advanceLexer()
        group.done(Kind.MATH)
    } else {
        mathDelimiter()
        group.done(Kind.MATH_DELIMITED)
    }
}

// √(x) drops the delimiters, but √(x)! keeps them because ! binds first.
private fun Parser.mathUnparen(minPrec: Int, stop: IElementType?): Boolean {
    var i = 1
    while (TRIVIA.contains(rawLookup(i))) i++
    val next = rawLookup(i)
    if (next == Kind.SLASH) return true
    if (minPrec == 0) return false
    if (i == 1 && (next == Kind.BANG || next == Kind.MATH_PRIMES)) return false
    return next == stop || !SCRIPTS.contains(next)
}

private fun Parser.mathArgs() {
    val args = mark()
    advanceLexer()
    val seen = HashSet<String>()
    while (!eof() && !at(ARGS_END)) {
        mathArg(seen)
        if (!eof() && !at(ARGS_END) && !eatIf(Kind.COMMA) && !eatIf(Kind.SEMICOLON)) expected("comma or semicolon")
    }
    expect(Kind.RIGHT_PAREN)
    args.done(Kind.MATH_ARGS)
}

private fun Parser.mathArg(seen: MutableSet<String>) {
    val arg = mark()
    val kind = when {
        eatIf(Kind.DOTS) -> Kind.SPREAD
        at(Kind.IDENT) || at(Kind.ERROR) && rawLookup(1) == Kind.COLON -> {
            if (at(Kind.IDENT) && !seen.add(tokenText!!)) error("Duplicate argument")
            expect(Kind.IDENT)
            expect(Kind.COLON)
            Kind.NAMED
        }
        else -> null
    }

    val body = mark()
    val count = mathExprs(ARG_END)
    if (count == 0 && kind == Kind.NAMED) expected("expression")
    if (count == 1) body.drop() else body.done(Kind.MATH)
    if (kind != null) arg.done(kind) else arg.drop()
}

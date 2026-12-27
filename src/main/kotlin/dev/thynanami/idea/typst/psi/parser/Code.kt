package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.PsiBuilder
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.CODE_END
import dev.thynanami.idea.typst.psi.CODE_EXPR
import dev.thynanami.idea.typst.psi.LITERAL
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.PATTERN
import dev.thynanami.idea.typst.psi.STMT
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.UNARY_OP
import dev.thynanami.idea.typst.psi.isNewline
import dev.thynanami.idea.typst.psi.isRustWhitespace
import dev.thynanami.idea.typst.psi.isTerminator
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private fun Parser.codeExprs() {
    if (depth >= MAX_DEPTH) return depthError(CODE_END)
    while (!eof() && !at(CODE_END)) {
        withNlMode(AtNewline.ContextualContinue) {
            if (!at(CODE_EXPR)) {
                unexpected()
                return@withNlMode
            }
            codeExpr()
            if (!eof() && !at(CODE_END) && !eatIf(Kind.SEMICOLON)) expected("semicolon or line break")
        }
    }
}

internal fun Parser.embeddedCodeExpr() {
    advanceLexer()
    withNlMode(AtNewline.Stop) {
        if (eof() || !adjacent()) {
            expected("expression")
            return@withNlMode
        }

        val statement = at(STMT)
        codeExprPrec(atomic = true, minPrec = 0)

        // A separated semicolon in math may start a new row of arguments.
        val semi = (statement || directlyAt(Kind.SEMICOLON)) && eatIf(Kind.SEMICOLON)
        if (statement && !semi && !atStatementEnd()) expected("semicolon or line break")
    }
}

private fun Parser.atStatementEnd(): Boolean {
    if (eof() || at(Kind.RIGHT_BRACKET)) return true
    // In the outer mode, ']' may be RightBrace and non-breaking spaces may be Text.
    if (at(Kind.RIGHT_BRACE) && tokenText == "]") return true
    if (!at(Kind.TEXT)) return false
    var i = 0
    while (true) {
        when (val kind = rawLookup(i)) {
            null, Kind.RIGHT_BRACKET -> return true
            Kind.SPACE, Kind.PARBREAK, Kind.TEXT -> {
                for (k in rawTokenTypeStart(i) until rawTokenTypeStart(i + 1)) {
                    val c = originalText[k].code
                    if (isNewline(c)) return true
                    if (!isRustWhitespace(c)) return false
                }
            }
            else -> if (!TRIVIA.contains(kind)) return false
        }
        i++
    }
}

internal fun Parser.codeExpr() = codeExprPrec(atomic = false, minPrec = 0)

internal fun Parser.codeExprPrec(atomic: Boolean, minPrec: Int): Unit = nested {
    var expr = mark()
    if (!atomic && at(UNARY_OP)) {
        val precedence = if (at(Kind.NOT)) 4 else 7
        advanceLexer()
        codeExprPrec(false, precedence)
        expr = expr.wrap(Kind.UNARY)
    } else {
        codePrimary(atomic)
    }

    while (true) {
        if (directlyAt(Kind.LEFT_PAREN) || directlyAt(Kind.LEFT_BRACKET)) {
            args()
            expr = expr.wrap(Kind.FUNC_CALL)
            continue
        }

        if (atomic && !(directlyAt(Kind.DOT) && rawLookup(1) == Kind.IDENT)) break
        if (eatIf(Kind.DOT)) {
            expect(Kind.IDENT)
            expr = expr.wrap(Kind.FIELD_ACCESS)
            continue
        }

        val precedence = when (tokenType) {
            Kind.STAR, Kind.SLASH -> 6
            Kind.PLUS, Kind.MINUS -> 5
            Kind.EQ_EQ, Kind.EXCL_EQ, Kind.LT, Kind.LT_EQ, Kind.GT, Kind.GT_EQ, Kind.IN, Kind.NOT -> 4
            Kind.AND -> 3
            Kind.OR -> 2
            Kind.EQ, Kind.PLUS_EQ, Kind.HYPH_EQ, Kind.STAR_EQ, Kind.SLASH_EQ -> 1
            else -> break
        }
        if (precedence < minPrec) break
        if (eatIf(Kind.NOT) && !at(Kind.IN)) {
            expected("keyword 'in'")
            break
        }
        advanceLexer()
        codeExprPrec(false, if (precedence == 1) precedence else precedence + 1)
        expr = expr.wrap(Kind.BINARY)
    }
    expr.drop()
}

private fun Parser.codePrimary(atomic: Boolean) {
    when (tokenType) {
        Kind.IDENT, Kind.UNDERSCORE -> {
            val discard = at(Kind.UNDERSCORE)
            if (atomic) {
                if (discard) unexpected() else advanceLexer()
                return
            }
            val start = mark()
            advanceLexer()
            when {
                at(Kind.ARROW) -> {
                    val closure = start.wrap(Kind.PARAMS)
                    advanceLexer()
                    codeExpr()
                    closure.done(Kind.CLOSURE)
                }
                discard && eatIf(Kind.EQ) -> {
                    codeExpr()
                    start.done(Kind.DESTRUCT_ASSIGNMENT)
                }
                discard -> start.error("Expected expression")
                else -> start.drop()
            }
        }
        Kind.LEFT_BRACE -> codeBlock()
        Kind.LEFT_BRACKET -> contentBlock()
        Kind.LEFT_PAREN -> exprWithParen(atomic)
        Kind.DOLLAR -> equation()
        Kind.RAW_DELIM -> raw()
        Kind.LET -> letBinding()
        Kind.SET -> setRule()
        Kind.SHOW -> showRule()
        Kind.CONTEXT -> keyword(Kind.CONTEXTUAL) { codeExprPrec(atomic, 0) }
        Kind.IF -> conditional()
        Kind.WHILE -> keyword(Kind.WHILE_LOOP) {
            codeExpr()
            block()
        }
        Kind.FOR -> forLoop()
        Kind.IMPORT -> moduleImport()
        Kind.INCLUDE -> keyword(Kind.MODULE_INCLUDE) { codeExpr() }
        Kind.BREAK -> keyword(Kind.LOOP_BREAK) {}
        Kind.CONTINUE -> keyword(Kind.LOOP_CONTINUE) {}
        Kind.RETURN -> keyword(Kind.FUNC_RETURN) { if (at(CODE_EXPR)) codeExpr() }
        else -> when {
            at(LITERAL) -> advanceLexer()
            atomic -> unexpected()
            else -> expected("expression")
        }
    }
}

private fun Parser.block() {
    when (tokenType) {
        Kind.LEFT_BRACKET -> contentBlock()
        Kind.LEFT_BRACE -> codeBlock()
        else -> expected("block")
    }
}

private fun Parser.codeBlock() {
    val block = mark()
    withNlMode(AtNewline.Continue) {
        advanceLexer()
        val code = mark()
        codeExprs()
        code.done(Kind.CODE)
        if (at(Kind.RIGHT_BRACE) && tokenText == "}") advanceLexer() else expected("}")
    }
    block.done(Kind.CODE_BLOCK)
}

private inline fun Parser.keyword(kind: IElementType, body: () -> Unit) {
    val statement = mark()
    advanceLexer()
    body()
    statement.done(kind)
}

private fun Parser.letBinding() = keyword(Kind.LET_BINDING) {
    val binding = mark()
    val ident = eatIf(Kind.IDENT)
    val closure = ident && directlyAt(Kind.LEFT_PAREN)
    if (closure) params() else if (!ident) pattern()
    val assigned = if (closure || !ident) expect(Kind.EQ) else eatIf(Kind.EQ)
    if (assigned) codeExpr()
    if (closure) binding.done(Kind.CLOSURE) else binding.drop()
}

private fun Parser.setRule() = keyword(Kind.SET_RULE) {
    var target = mark()
    expect(Kind.IDENT)
    while (eatIf(Kind.DOT)) {
        expect(Kind.IDENT)
        target = target.wrap(Kind.FIELD_ACCESS)
    }
    target.drop()
    args()
    if (eatIf(Kind.IF)) codeExpr()
}

private fun Parser.showRule() = keyword(Kind.SHOW_RULE) {
    if (!at(Kind.COLON)) codeExpr()
    if (expect(Kind.COLON)) codeExpr()
}

private fun Parser.conditional() {
    val branches = ArrayDeque<PsiBuilder.Marker>()
    do {
        branches.addLast(mark())
        advanceLexer()
        codeExpr()
        block()
        if (!eatIf(Kind.ELSE)) break
        if (!at(Kind.IF)) {
            block()
            break
        }
    } while (true)
    while (branches.isNotEmpty()) branches.removeLast().done(Kind.CONDITIONAL)
}

private fun Parser.forLoop() = keyword(Kind.FOR_LOOP) {
    pattern()
    if (at(Kind.COMMA)) {
        unexpected("Destructuring patterns must be wrapped in parentheses")
        if (at(PATTERN)) pattern()
    }
    expect(Kind.IN)
    codeExpr()
    block()
}

private fun Parser.moduleImport() = keyword(Kind.MODULE_IMPORT) {
    codeExpr()
    if (eatIf(Kind.AS)) expect(Kind.IDENT)
    if (eatIf(Kind.COLON)) {
        if (at(Kind.LEFT_PAREN)) {
            withNlMode(AtNewline.Continue) {
                advanceLexer()
                importItems()
                expect(Kind.RIGHT_PAREN)
            }
        } else if (!eatIf(Kind.STAR)) {
            importItems()
        }
    }
}

private fun Parser.importItems() {
    // An empty marker would attach the trivia after ':' to the import.
    if (tokenType.isTerminator()) return
    val items = mark()
    while (!tokenType.isTerminator()) {
        val path = mark()
        if (!eatIf(Kind.IDENT)) unexpected()
        while (eatIf(Kind.DOT)) expect(Kind.IDENT)
        path.done(Kind.IMPORT_ITEM_PATH)

        if (at(Kind.AS)) {
            val renamed = path.precede()
            advanceLexer()
            expect(Kind.IDENT)
            renamed.done(Kind.RENAMED_IMPORT_ITEM)
        }
        if (!tokenType.isTerminator()) expect(Kind.COMMA)
    }
    items.done(Kind.IMPORT_ITEMS)
}

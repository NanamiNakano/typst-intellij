package dev.thynanami.idea.typst.psi.parser

import com.intellij.lang.PsiBuilder
import com.intellij.lang.WhitespacesBinders
import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.AtNewline
import dev.thynanami.idea.typst.psi.CALL_OPENERS
import dev.thynanami.idea.typst.psi.CODE_END
import dev.thynanami.idea.typst.psi.CODE_EXPRESSION
import dev.thynanami.idea.typst.psi.DeclarationType
import dev.thynanami.idea.typst.psi.LITERAL
import dev.thynanami.idea.typst.psi.MAX_DEPTH
import dev.thynanami.idea.typst.psi.PATTERN
import dev.thynanami.idea.typst.psi.STATEMENT
import dev.thynanami.idea.typst.psi.TRIVIA
import dev.thynanami.idea.typst.psi.isNewline
import dev.thynanami.idea.typst.psi.isRustWhitespace
import dev.thynanami.idea.typst.psi.isTerminator
import dev.thynanami.idea.typst.psi.tree.BINARY_OPERATORS
import dev.thynanami.idea.typst.psi.tree.BinaryOperator
import dev.thynanami.idea.typst.psi.tree.UNARY_OPERATORS
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

private fun Parser.codeExpressions() {
    if (depth >= MAX_DEPTH) return depthError(CODE_END)
    while (!eof() && !at(CODE_END)) {
        withNewlineMode(AtNewline.ContextualContinue) {
            if (!at(CODE_EXPRESSION)) {
                unexpected()
                return@withNewlineMode
            }
            codeExpression()
            if (!eof() && !at(CODE_END) && !eatIf(Kind.SEMICOLON)) {
                expected("semicolon or line break")
                if (at(Kind.LABEL)) {
                    hint(
                        "labels can only be applied in markup mode",
                        "try wrapping your code in a markup block (`[ ]`)",
                    )
                }
            }
        }
    }
}

internal fun Parser.embeddedCodeExpression(inMarkup: Boolean = false) {
    advanceLexer()
    withNewlineMode(AtNewline.Stop) {
        if (eof() || !adjacent()) {
            expected("expression")
            return@withNewlineMode
        }

        val statement = at(STATEMENT)
        val label = if (inMarkup && at(Kind.LABEL)) mark() else null
        codeExpression(atomic = true)
        if (label != null) {
            if (parsedKind(label) == Kind.LABEL) label.collapse(DeclarationType.LABEL) else label.drop()
        }

        // A separated semicolon in math may start a new row of arguments.
        val consumedSemicolon = (statement || directlyAt(Kind.SEMICOLON)) && eatIf(Kind.SEMICOLON)
        if (statement && !consumedSemicolon && !atStatementEnd()) expected("semicolon or line break")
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

internal fun Parser.codeExpression(atomic: Boolean = false, minimumPrecedence: Int = 0): Unit = nested {
    var expression = mark()
    val unaryOperator = UNARY_OPERATORS[tokenType]
    if (unaryOperator != null && atomic) {
        unexpected("to use a unary operator here, wrap the entire expression in parentheses")
    } else if (unaryOperator != null) {
        advanceLexer()
        codeExpression(minimumPrecedence = unaryOperator.precedence)
        expression = expression.wrap(Kind.UNARY)
    } else {
        codePrimary(atomic, expression)
    }

    while (true) {
        if (at(CALL_OPENERS) && adjacent()) {
            arguments()
            expression = expression.wrap(Kind.FUNC_CALL)
            continue
        }

        if (atomic && !(directlyAt(Kind.DOT) && rawLookup(1) == Kind.IDENT)) break
        if (eatIf(Kind.DOT)) {
            expect(Kind.IDENT)
            expression = expression.wrap(Kind.FIELD_ACCESS)
            continue
        }

        val binaryOperator = BINARY_OPERATORS[tokenType] ?: break
        val precedence = binaryOperator.precedence
        if (precedence < minimumPrecedence) break
        advanceLexer()
        if (binaryOperator == BinaryOperator.NotIn && !eatIf(Kind.IN)) {
            expected("keyword `in`")
            break
        }
        val rightOperandPrecedence = if (binaryOperator.rightAssociative) precedence else precedence + 1
        codeExpression(minimumPrecedence = rightOperandPrecedence)
        expression = expression.wrap(Kind.BINARY)
    }
    expression.drop()
}

private fun Parser.codePrimary(atomic: Boolean, expression: PsiBuilder.Marker) {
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
                    val params = if (discard) start else start.wrapDeclaration()
                    val closure = params.wrap(Kind.PARAMS)
                    advanceLexer()
                    codeExpression()
                    closure.done(Kind.CLOSURE)
                }
                discard && eatIf(Kind.EQ) -> {
                    codeExpression()
                    start.done(Kind.DESTRUCT_ASSIGNMENT)
                }
                discard -> start.report("expected expression, found underscore")
                else -> start.drop()
            }
        }
        Kind.LEFT_BRACE -> codeBlock()
        Kind.LEFT_BRACKET -> contentBlock()
        Kind.LEFT_PAREN -> expressionWithParentheses(atomic)
        Kind.DOLLAR -> equation()
        Kind.RAW_DELIM -> raw()
        Kind.LET -> letBinding()
        Kind.SET -> setRule()
        Kind.SHOW -> showRule()
        Kind.CONTEXT -> keyword(Kind.CONTEXTUAL) { codeExpression(atomic) }
        Kind.IF -> conditional()
        Kind.WHILE -> keyword(Kind.WHILE_LOOP) {
            codeExpression()
            block()
        }
        Kind.FOR -> forLoop()
        Kind.IMPORT -> moduleImport()
        Kind.INCLUDE -> keyword(Kind.MODULE_INCLUDE) { codeExpression() }
        Kind.BREAK -> keyword(Kind.LOOP_BREAK) {}
        Kind.CONTINUE -> keyword(Kind.LOOP_CONTINUE) {}
        Kind.RETURN -> keyword(Kind.FUNC_RETURN) { if (at(CODE_EXPRESSION)) codeExpression() }
        else -> when {
            at(LITERAL) -> advanceLexer()
            atomic -> unexpected()
            else -> expected("expression", operand = expression)
        }
    }
}

private fun PsiBuilder.Marker.wrapDeclaration(): PsiBuilder.Marker {
    collapse(DeclarationType.IDENT)
    return precede()
}

private fun Parser.block() {
    when (tokenType) {
        Kind.LEFT_BRACKET -> contentBlock()
        Kind.LEFT_BRACE -> codeBlock()
        else -> expected("block")
    }
}

internal fun Parser.codeBlock() {
    val block = mark()
    withNewlineMode(AtNewline.Continue) {
        val open = openDelimiter()
        val code = mark()
        codeExpressions()
        code.done(Kind.CODE)
        closeDelimiter(open, Kind.RIGHT_BRACE)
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
    val hasIdentifier = at(Kind.IDENT)
    if (hasIdentifier) convertAndEat(DeclarationType.IDENT)
    val closure = hasIdentifier && directlyAt(Kind.LEFT_PAREN)
    if (closure) parameters() else if (!hasIdentifier) pattern()
    val assigned = if (closure || !hasIdentifier) expect(Kind.EQ) else eatIf(Kind.EQ)
    if (assigned) codeExpression()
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
    arguments()
    if (eatIf(Kind.IF)) codeExpression()
}

private fun Parser.showRule() = keyword(Kind.SHOW_RULE) {
    // If the colon is missing, suggest inserting it directly after show.
    val selector = mark()
    if (!at(Kind.COLON)) codeExpression()
    if (eatIf(Kind.COLON)) {
        codeExpression()
    } else {
        val missing = selector.precede()
        missing.reportBefore(selector, "expected colon")
        missing.setCustomEdgeTokenBinders(WhitespacesBinders.GREEDY_LEFT_BINDER, null)
    }
    selector.drop()
}

private fun Parser.conditional() {
    val branches = ArrayDeque<PsiBuilder.Marker>()
    do {
        branches.addLast(mark())
        advanceLexer()
        codeExpression()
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
    val seen = HashSet<String>()
    pattern(seen = seen)
    if (at(Kind.COMMA)) {
        val comma = mark()
        advanceLexer()
        comma.report("unexpected comma", "destructuring patterns must be wrapped in parentheses")
        if (at(PATTERN)) pattern(seen = seen)
    }
    expect(Kind.IN)
    codeExpression()
    block()
}

private fun Parser.moduleImport() = keyword(Kind.MODULE_IMPORT) {
    codeExpression()
    if (eatIf(Kind.AS)) importAlias()
    if (eatIf(Kind.COLON)) {
        if (at(Kind.LEFT_PAREN)) {
            withNewlineMode(AtNewline.Continue) {
                val open = openDelimiter()
                importItems()
                closeDelimiter(open, Kind.RIGHT_PAREN)
            }
        } else if (!eatIf(Kind.STAR)) {
            importItems()
        }
    }
}

private fun Parser.importAlias() {
    if (at(Kind.IDENT)) convertAndEat(DeclarationType.IDENT) else expect(Kind.IDENT)
}

private fun Parser.importNameSegment() {
    when (lookAhead(1)) {
        Kind.AS, Kind.DOT -> advanceLexer()
        else -> convertAndEat(DeclarationType.IDENT)
    }
}

private fun Parser.importItems() {
    val items = mark()
    while (!tokenType.isTerminator()) {
        // A stray token in place of the separator belongs between paths.
        val stray = !at(Kind.IDENT) && afterMissingToken()
        if (stray) unexpected()
        val path = mark()
        if (!stray) {
            if (at(Kind.IDENT)) importNameSegment() else unexpected()
        }
        while (eatIf(Kind.DOT)) {
            if (at(Kind.IDENT)) importNameSegment() else expect(Kind.IDENT)
        }
        path.done(Kind.IMPORT_ITEM_PATH)

        if (at(Kind.AS)) {
            val renamed = path.precede()
            if (stray) renamed.setCustomEdgeTokenBinders(WhitespacesBinders.GREEDY_LEFT_BINDER, null)
            advanceLexer()
            importAlias()
            renamed.done(Kind.RENAMED_IMPORT_ITEM)
        }
        if (!tokenType.isTerminator()) expect(Kind.COMMA)
    }
    items.done(Kind.IMPORT_ITEMS)
}

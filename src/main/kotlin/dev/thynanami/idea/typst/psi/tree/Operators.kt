package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.PsiBinary
import dev.thynanami.idea.typst.psi.PsiExpr
import dev.thynanami.idea.typst.psi.PsiUnary
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

enum class UnaryOperator(internal val token: IElementType, val symbol: String, val precedence: Int) {
    Plus(Kind.PLUS, "+", 7),
    Minus(Kind.MINUS, "-", 7),
    Not(Kind.NOT, "not", 4)
}

enum class BinaryOperator(
    internal val firstToken: IElementType,
    val symbol: String,
    val precedence: Int,
    val rightAssociative: Boolean = false,
) {
    Multiply(Kind.STAR, "*", 6),
    Divide(Kind.SLASH, "/", 6),
    Add(Kind.PLUS, "+", 5),
    Subtract(Kind.MINUS, "-", 5),
    Equal(Kind.EQ_EQ, "==", 4),
    NotEqual(Kind.EXCL_EQ, "!=", 4),
    Less(Kind.LT, "<", 4),
    LessOrEqual(Kind.LT_EQ, "<=", 4),
    Greater(Kind.GT, ">", 4),
    GreaterOrEqual(Kind.GT_EQ, ">=", 4),
    In(Kind.IN, "in", 4),
    NotIn(Kind.NOT, "not in", 4),
    And(Kind.AND, "and", 3),
    Or(Kind.OR, "or", 2),
    Assign(Kind.EQ, "=", 1, rightAssociative = true),
    AddAssign(Kind.PLUS_EQ, "+=", 1, rightAssociative = true),
    SubtractAssign(Kind.HYPH_EQ, "-=", 1, rightAssociative = true),
    MultiplyAssign(Kind.STAR_EQ, "*=", 1, rightAssociative = true),
    DivideAssign(Kind.SLASH_EQ, "/=", 1, rightAssociative = true)
}

internal val UNARY_OPERATORS = UnaryOperator.entries.associateBy { it.token }
internal val BINARY_OPERATORS = BinaryOperator.entries.associateBy { it.firstToken }

val PsiUnary.operator: UnaryOperator? get() = UNARY_OPERATORS[firstChild?.syntaxKind]
val PsiUnary.operand: PsiExpr? get() = lastChild as? PsiExpr

// The parser only forms a binary node for 'not' after consuming 'in'.
val PsiBinary.operator: BinaryOperator? get() = BINARY_OPERATORS[firstChild?.nextSignificantSibling?.syntaxKind]
val PsiBinary.left: PsiExpr? get() = firstChild as? PsiExpr
val PsiBinary.right: PsiExpr? get() = lastChild as? PsiExpr

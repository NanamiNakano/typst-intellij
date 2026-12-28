package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import dev.thynanami.idea.typst.psi.COMMENTS
import dev.thynanami.idea.typst.psi.KEYWORD
import dev.thynanami.idea.typst.psi.TYPST_FILE
import dev.thynanami.idea.typst.psi.syntaxKind
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

enum class SyntaxMode { Markup, Code, Math }

/** The mode immediately after this node's parent. */
val PsiElement.parentMode: SyntaxMode? get() = parent?.modeAfter

/** The mode immediately after this node, or null inside comments and raw text. */
val PsiElement.modeAfter: SyntaxMode?
    get() {
        // PsiBuilder keeps the rejected tokens inside the error. Typst treats it as a single leaf.
        if (parent is PsiErrorElement) return parentMode
        return when (node?.elementType?.syntaxKind) {
            null, TYPST_FILE, in COMMENTS, Kind.RAW_LANG, Kind.RAW_TRIMMED -> null
            Kind.TEXT -> if (parent?.syntaxKind == Kind.RAW) null else SyntaxMode.Markup
            Kind.RAW_DELIM -> if (prevSibling == null) null else parentMode
            Kind.DOLLAR -> if (prevSibling == null) SyntaxMode.Math else parentMode
            // Leading and trailing spaces are outside the Math node.
            Kind.SPACE -> if (parent?.syntaxKind == Kind.EQUATION) SyntaxMode.Math else parentMode
            Kind.RAW, Kind.LABEL, Kind.EQUATION, Kind.IDENT, Kind.STR, Kind.CONTENT_BLOCK ->
                if (prevSibling?.syntaxKind == Kind.HASH) SyntaxMode.Code else parentMode

            Kind.MARKUP, Kind.PARBREAK, Kind.SHORTHAND, Kind.SMART_QUOTE, Kind.STRONG, Kind.EMPH,
            Kind.LINK, Kind.REF, Kind.REF_MARKER, Kind.HEADING, Kind.HEADING_MARKER, Kind.LIST_ITEM,
            Kind.LIST_MARKER, Kind.ENUM_ITEM, Kind.ENUM_MARKER, Kind.TERM_ITEM, Kind.TERM_MARKER,
            Kind.LEFT_BRACKET -> SyntaxMode.Markup

            Kind.MATH, Kind.MATH_TEXT, Kind.MATH_IDENT, Kind.MATH_FIELD_ACCESS, Kind.MATH_SHORTHAND,
            Kind.MATH_ALIGN_POINT, Kind.MATH_CALL, Kind.MATH_ARGS, Kind.MATH_DELIMITED, Kind.MATH_ATTACH,
            Kind.MATH_PRIMES, Kind.MATH_FRAC, Kind.MATH_ROOT, Kind.HAT, Kind.ROOT, Kind.BANG -> SyntaxMode.Math

            in KEYWORD, Kind.HASH, Kind.LEFT_BRACE, Kind.RIGHT_BRACE, Kind.PLUS, Kind.MINUS, Kind.EQ,
            Kind.EQ_EQ, Kind.EXCL_EQ, Kind.LT, Kind.LT_EQ, Kind.GT, Kind.GT_EQ, Kind.PLUS_EQ, Kind.HYPH_EQ,
            Kind.STAR_EQ, Kind.SLASH_EQ, Kind.ARROW, Kind.CODE, Kind.BOOL, Kind.INT, Kind.FLOAT, Kind.NUMERIC,
            Kind.CODE_BLOCK, Kind.PARENTHESIZED, Kind.ARRAY, Kind.DICT, Kind.KEYED, Kind.UNARY, Kind.BINARY,
            Kind.FIELD_ACCESS, Kind.FUNC_CALL, Kind.ARGS, Kind.CLOSURE, Kind.PARAMS, Kind.LET_BINDING,
            Kind.SET_RULE, Kind.SHOW_RULE, Kind.CONTEXTUAL, Kind.CONDITIONAL, Kind.WHILE_LOOP, Kind.FOR_LOOP,
            Kind.MODULE_IMPORT, Kind.IMPORT_ITEMS, Kind.IMPORT_ITEM_PATH, Kind.RENAMED_IMPORT_ITEM,
            Kind.MODULE_INCLUDE, Kind.LOOP_BREAK, Kind.LOOP_CONTINUE, Kind.FUNC_RETURN, Kind.DESTRUCTURING,
            Kind.DESTRUCT_ASSIGNMENT -> SyntaxMode.Code

            else -> parentMode
        }
    }

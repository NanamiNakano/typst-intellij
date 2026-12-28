package dev.thynanami.idea.typst.psi

import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal const val MAX_DEPTH = 256

internal fun IElementType?.isTerminator() = this == null || this == Kind.SEMICOLON || CODE_END.contains(this)

internal enum class AtNewline {
    Continue, Stop, ContextualContinue, StopAtParagraphBreak, RequireColumn;

    inline fun stopAt(kind: IElementType, paragraphBreak: Boolean, indented: () -> Boolean) = when (this) {
        Continue -> false
        Stop -> true
        ContextualContinue -> kind != Kind.ELSE && kind != Kind.DOT
        StopAtParagraphBreak -> paragraphBreak
        RequireColumn -> !indented()
    }
}

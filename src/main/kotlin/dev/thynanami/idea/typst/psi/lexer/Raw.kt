package dev.thynanami.idea.typst.psi.lexer

import com.intellij.psi.tree.IElementType
import dev.thynanami.idea.typst.psi.isNewline
import dev.thynanami.idea.typst.psi.isRustWhitespace
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

internal fun CharSequence.splitRaw(start: Int, end: Int, emit: (Int, IElementType) -> Unit) {
    var previous = start
    fun push(position: Int, kind: IElementType) {
        if (position > previous) emit(position, kind)
        previous = position
    }

    var body = start + 1
    if (end - start > 2) while (this[body] == '`') body++
    val close = end - (body - start)
    push(body, Kind.RAW_DELIM)

    if (body == start + 1) {
        forEachLine(body, close) { from, to ->
            push(from, Kind.RAW_TRIMMED)
            push(to, Kind.TEXT)
        }
    } else {
        if (body < close && isIdentifierStart(Character.codePointAt(this, body))) {
            body = identifierEnd(body, close)
            push(body, Kind.RAW_LANG)
        }
        var dedent = Int.MAX_VALUE
        forEachLine(body, close) { from, to ->
            if (from != body && dedent > 0) {
                val spaces = leadingWhitespace(from, to)
                // The closing fence's indentation counts even on a blank line.
                if (to == close || spaces < to - from) dedent = minOf(dedent, spaces)
            }
        }
        forEachLine(body, close) { from, to ->
            if ((from == body || to == close) && leadingWhitespace(from, to) == to - from) return@forEachLine
            val indent = when {
                from != body -> minOf(dedent, to - from)
                this[from] == ' ' -> 1
                else -> 0
            }
            var textEnd = to
            if (to == close && this[to - 1] == ' ') {
                var i = to - 1
                while (i > from && isRustWhitespace(this[i - 1].code)) i--
                if (i > from && this[i - 1] == '`') textEnd--
            }
            push(from + indent, Kind.RAW_TRIMMED)
            push(textEnd, Kind.TEXT)
        }
        push(close, Kind.RAW_TRIMMED)
    }
    push(end, Kind.RAW_DELIM)
}

private inline fun CharSequence.forEachLine(start: Int, end: Int, visit: (Int, Int) -> Unit) {
    var i = start
    while (true) {
        val from = i
        while (i < end && !isNewline(this[i].code)) i++
        visit(from, i)
        if (i == end) return
        if (this[i++] == '\r' && i < end && this[i] == '\n') i++
    }
}

private fun CharSequence.leadingWhitespace(start: Int, end: Int): Int {
    var i = start
    while (i < end && isRustWhitespace(this[i].code)) i++
    return i - start
}

package dev.thynanami.idea.typst.psi.tree

import com.intellij.psi.PsiWhiteSpace
import dev.thynanami.idea.typst.psi.*
import dev.thynanami.idea.typst.psi.SyntaxKind as Kind

val PsiMarkup.expressions: Sequence<PsiExpr> get() = childElements.filterIsInstance<PsiExpr>()

val PsiWhiteSpace.isParagraphBreak: Boolean
    get() = parent is PsiMarkup && node.chars.hasNewlines(0, textLength, 2)

val PsiStrong.body: PsiMarkup get() = markup
val PsiEmph.body: PsiMarkup get() = markup

val PsiRaw.lines: Sequence<PsiText> get() = childElements.filterIsInstance<PsiText>()
val PsiRaw.languageTag: PsiRawLang? get() = if (hasFence) firstChild.nextSibling as? PsiRawLang else null
val PsiRaw.isBlock: Boolean
    get() = hasFence && childElements.any { it.syntaxKind == Kind.RAW_TRIMMED && it.node.chars.hasNewlines(0, it.textLength) }

private val PsiRaw.hasFence: Boolean get() = firstChild is PsiRawDelim && firstChild.textLength >= 3

val PsiRef.target: String get() = firstChild.text.removePrefix("@")
val PsiRef.supplement: PsiContentBlock? get() = contentBlock

val PsiHeading.body: PsiMarkup get() = markup
val PsiHeading.depth: Int get() = firstChild.textLength

val PsiListItem.body: PsiMarkup get() = markup
val PsiEnumItem.body: PsiMarkup get() = markup
val PsiEnumItem.number: ULong? get() = firstChild.text.removeSuffix(".").toULongOrNull()

val PsiTermItem.term: PsiMarkup get() = markupList.first()
val PsiTermItem.description: PsiMarkup get() = markupList.last()

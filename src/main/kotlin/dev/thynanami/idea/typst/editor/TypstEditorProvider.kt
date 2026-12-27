package dev.thynanami.idea.typst.editor

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import dev.thynanami.idea.typst.isTypstMarkupFile

class TypstEditorProvider : FileEditorProvider, DumbAware {
    override fun accept(project: Project, file: VirtualFile) = file.isInLocalFileSystem && file.isTypstMarkupFile()

    override fun createEditor(project: Project, file: VirtualFile): FileEditor = TextEditorWithPreview(
        TextEditorProvider.getInstance().createEditor(project, file) as TextEditor,
        TypstPreviewEditor(project, file),
        "TypstSplitEditor",
    )

    override fun getEditorTypeId() = "typst-split-editor"

    override fun getPolicy() = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

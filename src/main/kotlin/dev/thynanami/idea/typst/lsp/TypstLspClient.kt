package dev.thynanami.idea.typst.lsp

import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.LogicalPosition
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorOpenRequest
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.wm.IdeFocusManager
import com.intellij.platform.lsp.api.Lsp4jClient
import com.intellij.platform.lsp.api.LspServerNotificationsHandler
import dev.thynanami.idea.typst.lsp.outline.TypstOutlineModel
import dev.thynanami.idea.typst.lsp.status.TypstStatusModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import org.eclipse.lsp4j.jsonrpc.services.JsonNotification

private val LOG = logger<TypstLspClient>()

class TypstLspClient(
    private val project: Project,
    serverNotificationsHandler: LspServerNotificationsHandler,
    private val descriptor: TinymistLanguageServerDescriptor,
) : Lsp4jClient(serverNotificationsHandler) {
    private val languageServer = project.service<TinymistLanguageServer>()
    private val statusModel = project.service<TypstStatusModel>()
    private val outlineModel = project.service<TypstOutlineModel>()

    private class Preview(val onDisposed: () -> Unit, val scroll: suspend (PreviewScrollRequest) -> Unit)

    private val previews = mutableMapOf<String, Preview>()
    private var stopped = false

    fun registerPreview(
        taskId: String,
        onDisposed: () -> Unit,
        scroll: suspend (PreviewScrollRequest) -> Unit,
    ): Boolean = synchronized(previews) {
        if (stopped) return false
        previews[taskId] = Preview(onDisposed, scroll)
        true
    }

    fun unregisterPreview(taskId: String) {
        removePreview(taskId)
    }

    private fun removePreview(taskId: String): Preview? = synchronized(previews) {
        previews.remove(taskId)
    }

    fun navigateOutline(item: OutlineItem) {
        languageServer.launch {
            val targets = synchronized(previews) { previews.values.toList() }
            for (preview in targets) {
                for (request in item.scrollRequests()) {
                    try {
                        preview.scroll(request)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        LOG.warn("Could not navigate Typst outline", error)
                    }
                }
            }
        }
    }

    fun serverStopped() {
        if (!project.isDisposed) statusModel.serverStopped(this)
        val removed = synchronized(previews) {
            stopped = true
            previews.values.toList().also { previews.clear() }
        }
        removed.forEach { it.onDisposed() }
    }

    @JsonNotification("tinymist/compileStatus")
    fun handleCompileStatus(status: TinymistCompileStatus) {
        if (!project.isDisposed) statusModel.update(this, status)
    }

    @JsonNotification("tinymist/documentOutline")
    fun handleDocumentOutline(outline: DocumentOutline) {
        if (!project.isDisposed) outlineModel.update(outline)
    }

    @JsonNotification("tinymist/preview/dispose")
    fun handlePreviewDisposed(disposed: PreviewDisposed) {
        removePreview(disposed.taskId)?.onDisposed?.invoke()
    }

    @Suppress("UnstableApiUsage") // The suspending open request replaces the deprecated blocking openFile.
    @JsonNotification("tinymist/preview/scrollSource")
    fun handleScrollSource(jump: SourceJump) {
        LOG.info("Preview asked to scroll to " + jump.filepath + " at " + jump.start)

        val position = jump.start?.takeIf { it.size >= 2 } ?: return
        val file = LocalFileSystem.getInstance().findFileByPath(jump.filepath)
        if (file == null) {
            LOG.warn("Cannot scroll to unknown file " + jump.filepath)
            return
        }

        languageServer.launch(Dispatchers.EDT) {
            if (project.isDisposed || languageServer.running()?.descriptor !== descriptor) return@launch

            val manager = FileEditorManager.getInstance(project)
            val editors = manager.openFile(file, FileEditorOpenRequest.withFocus(true)).allEditors
            val editor = editors.firstNotNullOfOrNull(::textEditorOf)
            if (editor == null) {
                LOG.warn("No text editor to scroll among " + editors.map { it.javaClass.name })
                return@launch
            }

            manager.awaitLoaded(editor)
            editor.caretModel.moveToLogicalPosition(LogicalPosition(position[0], position[1]))
            editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
            IdeFocusManager.getInstance(project).requestFocus(editor.contentComponent, true)
        }
    }

    private fun textEditorOf(fileEditor: FileEditor): Editor? = when (fileEditor) {
        is TextEditorWithPreview -> fileEditor.textEditor.editor
        is TextEditor -> fileEditor.editor
        else -> null
    }
}

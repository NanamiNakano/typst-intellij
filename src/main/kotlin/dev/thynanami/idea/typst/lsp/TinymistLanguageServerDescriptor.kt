package dev.thynanami.idea.typst.lsp

import com.google.gson.JsonObject
import com.intellij.application.options.CodeStyle
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.components.service
import com.intellij.openapi.project.BaseProjectDirectories.Companion.getBaseDirectories
import com.intellij.openapi.project.Project
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.lsp.api.Lsp4jClient
import com.intellij.platform.lsp.api.LspClientDescriptor
import com.intellij.platform.lsp.api.LspServerListener
import com.intellij.platform.lsp.api.LspServerNotificationsHandler
import com.intellij.platform.lsp.api.customization.LspCodeLensSupport
import com.intellij.platform.lsp.api.customization.LspCompletionSupport
import com.intellij.platform.lsp.api.customization.LspCustomization
import com.intellij.platform.lsp.api.customization.LspDiagnosticsSupport
import com.intellij.platform.lsp.api.customization.LspDocumentHighlightsSupport
import com.intellij.platform.lsp.api.customization.LspFormattingSupport
import com.intellij.platform.lsp.api.customization.LspInlayHintSupport
import com.intellij.platform.lsp.api.customization.LspRenameSupport
import com.intellij.platform.lsp.api.customization.LspSelectionRangeSupport
import com.intellij.platform.lsp.api.customization.LspSemanticTokensCustomizer
import com.intellij.platform.lsp.api.customization.LspSemanticTokensDisabled
import com.intellij.psi.PsiFile
import dev.thynanami.idea.typst.TypstFileTypeBase
import dev.thynanami.idea.typst.config.TypstSettings
import dev.thynanami.idea.typst.isTypstFile
import dev.thynanami.idea.typst.lsp.status.TypstStatusModel
import dev.thynanami.idea.typst.typm.TypmProjectLayout
import kotlinx.coroutines.CancellationException
import org.eclipse.lsp4j.CodeLens
import org.eclipse.lsp4j.InitializeResult
import java.nio.file.Path

class TinymistLanguageServerDescriptor(private val languageServerPath: Path, project: Project) :
    LspClientDescriptor(
        project,
        "Tinymist",
        // filtering for a file system path allows us to get around some Jupyter strangeness, where
        // a file called Remote Server is said to be one of the base directories, causing the
        // language server to crash
        *project.getBaseDirectories().filter { it.hasFileSystemPath() }.toTypedArray()
    ) {

    private class Preview(val onDisposed: () -> Unit, val scroll: suspend (PreviewScrollRequest) -> Unit)

    private val previews = mutableMapOf<String, Preview>()
    private var stopped = false
    private val languageServer = project.service<TinymistLanguageServer>()
    private val statusModel = project.service<TypstStatusModel>()

    override fun createLsp4jClient(handler: LspServerNotificationsHandler): Lsp4jClient {
        statusModel.serverStarted(this)
        return TypstLspClient(project, handler, this)
    }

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

    fun previewDisposed(taskId: String) {
        removePreview(taskId)?.onDisposed?.invoke()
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
                        logger<TinymistLanguageServerDescriptor>().warn("Could not navigate Typst outline", error)
                    }
                }
            }
        }
    }

    override val lspServerListener: LspServerListener = ServerListener()

    private inner class ServerListener : LspServerListener {
        override fun serverInitialized(params: InitializeResult) {
            synchronizeTinymistCodeStyle(project)
            if (!project.isDisposed) {
                languageServer.serverInitialized(this@TinymistLanguageServerDescriptor)
            }
        }

        override fun serverStopped(shutdownNormally: Boolean) {
            if (!project.isDisposed) {
                statusModel.serverStopped(this@TinymistLanguageServerDescriptor)
            }
            val removed = synchronized(previews) {
                stopped = true
                previews.values.toList().also {
                    previews.clear()
                }
            }
            removed.forEach { it.onDisposed() }
        }
    }

    override fun createCommandLine(): GeneralCommandLine =
        TypmProjectLayout(project.basePath).applyEnvironment(GeneralCommandLine(languageServerPath.toString()))

    override fun isSupportedFile(file: VirtualFile): Boolean {
        if (!file.isInLocalFileSystem) return false
        if (file.isTypstFile()) return true
        // Like Tinymist's VS Code client, synchronize all non-Typst text inputs, not
        // just known bibliography extensions. The platform owns document versions,
        // open/change/save/close notifications, and replay after a server restart.
        return !file.isDirectory && !file.fileType.isBinary &&
            !machineChanges.containsMatchIn(file.path) && !mirrorLog.containsMatchIn(file.name)
    }

    override val lspCustomization: LspCustomization = TinymistLspCustomization()

    override fun createInitializationOptions(): JsonObject = tinymistFormattingOptions(
        CodeStyle.getSettings(project),
        TypstSettings.getInstance().formatter,
    ).toJson().apply {
        addProperty("compileStatus", "enable")
        addProperty("customizedShowDocument", true)
    }

    private companion object {
        // Same generated-file exclusions as editors/vscode/src/language.ts in Tinymist.
        val machineChanges = Regex("[/\\\\](node_modules|target|\\.git)[/\\\\]")
        val mirrorLog = Regex("tinymist.*log$")
    }
}

private class TinymistLspCustomization : LspCustomization() {
    override val codeLensCustomizer: LspCodeLensSupport = TinymistCodeLensSupport()

    override val completionCustomizer: LspCompletionSupport = TypstCompletionSupport()

    override val diagnosticsCustomizer: LspDiagnosticsSupport = TypstDiagnosticsSupport()

    override val documentHighlightsCustomizer: LspDocumentHighlightsSupport = TypstDocumentHighlightsSupport()

    override val semanticTokensCustomizer: LspSemanticTokensCustomizer =
        if (TypstSettings.getInstance().semanticHighlighting) TypstSemanticTokensSupport()
        else LspSemanticTokensDisabled

    override val formattingCustomizer: LspFormattingSupport = TinymistFormattingSupport()

    override val inlayHintCustomizer: LspInlayHintSupport = object : LspInlayHintSupport() {
        override fun shouldAskServerForInlayHints(file: VirtualFile): Boolean = file.isTypstFile()
    }

    override val selectionRangeCustomizer: LspSelectionRangeSupport = object : LspSelectionRangeSupport() {
        override fun shouldAskServerForSelectionRange(file: VirtualFile): Boolean = file.isTypstFile()
    }

    override val renameCustomizer: LspRenameSupport = object : LspRenameSupport() {
        override fun shouldRunRename(psiFile: PsiFile): Boolean =
            psiFile.virtualFile?.isTypstFile() == true && super.shouldRunRename(psiFile)
    }
}

private class TinymistCodeLensSupport : LspCodeLensSupport() {
    override fun shouldAskServerForCodeLenses(file: VirtualFile): Boolean = file.isTypstFile()

    override fun shouldDisplayCodeLens(file: VirtualFile, codeLens: CodeLens): Boolean =
        codeLens.command?.command != "tinymist.exportPdf"
}

private class TypstDocumentHighlightsSupport : LspDocumentHighlightsSupport() {
    override fun shouldAskServerForDocumentHighlights(psiFile: PsiFile): Boolean =
        psiFile.fileType is TypstFileTypeBase
}

private class TinymistFormattingSupport : LspFormattingSupport() {
    override fun shouldFormatThisFileExclusivelyByServer(
        file: VirtualFile,
        ideCanFormatThisFileItself: Boolean,
        serverExplicitlyWantsToFormatThisFile: Boolean,
    ): Boolean = file.isTypstFile()
}

private fun VirtualFile.hasFileSystemPath(): Boolean =
    path.startsWith("/") || path.contains("\\")

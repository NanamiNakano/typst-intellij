package dev.thynanami.idea.typst.lsp

import com.google.gson.JsonObject
import com.intellij.application.options.CodeStyle
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.components.service
import com.intellij.openapi.project.BaseProjectDirectories.Companion.getBaseDirectories
import com.intellij.openapi.project.Project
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
import dev.thynanami.idea.typst.isLocalTypstFile
import dev.thynanami.idea.typst.isTypstFile
import dev.thynanami.idea.typst.lsp.status.TypstStatusModel
import dev.thynanami.idea.typst.typm.TypmProjectLayout
import org.eclipse.lsp4j.CodeLens
import org.eclipse.lsp4j.InitializeResult
import java.nio.file.Path

class TinymistLanguageServerDescriptor(private val languageServerPath: Path, project: Project) :
    LspClientDescriptor(
        project,
        "Tinymist",
        *project.getBaseDirectories().filter { it.isInLocalFileSystem }.toTypedArray()
    ) {

    private val clientsInStartOrder = ArrayDeque<TypstLspClient>()
    private val languageServer = project.service<TinymistLanguageServer>()
    private val statusModel = project.service<TypstStatusModel>()

    override fun createLsp4jClient(handler: LspServerNotificationsHandler): Lsp4jClient {
        val client = TypstLspClient(project, handler, this)
        synchronized(clientsInStartOrder) { clientsInStartOrder.addLast(client) }
        statusModel.serverStarted(client)
        return client
    }

    private fun newestClient(): TypstLspClient? = synchronized(clientsInStartOrder) { clientsInStartOrder.lastOrNull() }

    private fun retireOldestClient() {
        synchronized(clientsInStartOrder) { clientsInStartOrder.removeFirstOrNull() }?.serverStopped()
    }

    fun registerPreview(
        taskId: String,
        onDisposed: () -> Unit,
        scroll: suspend (PreviewScrollRequest) -> Unit,
    ): Boolean = newestClient()?.registerPreview(taskId, onDisposed, scroll) == true

    fun unregisterPreview(taskId: String) {
        synchronized(clientsInStartOrder) { clientsInStartOrder.toList() }.forEach { it.unregisterPreview(taskId) }
    }

    fun navigateOutline(item: OutlineItem) {
        newestClient()?.navigateOutline(item)
    }

    override val lspServerListener: LspServerListener = ServerListener()

    private inner class ServerListener : LspServerListener {
        override fun serverInitialized(params: InitializeResult) {
            synchronizeTinymistCodeStyle(project)
            if (!project.isDisposed) {
                languageServer.serverInitialized(this@TinymistLanguageServerDescriptor)
            }
        }

        override fun serverStopped(shutdownNormally: Boolean) = retireOldestClient()
    }

    override fun createCommandLine(): GeneralCommandLine =
        TypmProjectLayout(project.basePath).applyEnvironment(GeneralCommandLine(languageServerPath.toString()))

    override fun isSupportedFile(file: VirtualFile): Boolean =
        file.isLocalTypstFile() || file.isInterestingNonTypst()

    override val lspCustomization: LspCustomization = TinymistLspCustomization()

    override fun createInitializationOptions(): JsonObject = tinymistFormattingOptions(
        CodeStyle.getSettings(project),
        TypstSettings.getInstance().formatter,
    ).toJson().apply {
        addProperty("compileStatus", "enable")
        addProperty("customizedShowDocument", true)
    }
}

// Same generated-file exclusions as editors/vscode/src/language.ts in Tinymist.
private val machineChanges = Regex("[/\\\\](node_modules|target|\\.git)[/\\\\]")
private val mirrorLog = Regex("tinymist.*log$")

private fun VirtualFile.isInterestingNonTypst(): Boolean =
    isInLocalFileSystem && !isDirectory && !fileType.isBinary &&
        !machineChanges.containsMatchIn(path) && !mirrorLog.containsMatchIn(name)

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

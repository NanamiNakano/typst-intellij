package dev.thynanami.idea.typst.lsp

import com.intellij.openapi.extensions.PluginAware
import com.intellij.openapi.extensions.PluginDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.lsp.api.LspClient
import com.intellij.platform.lsp.api.LspIntegrationProvider
import com.intellij.platform.lsp.api.lsWidget.LspClientWidgetItem
import dev.thynanami.idea.typst.TYPST_ICON
import dev.thynanami.idea.typst.config.TypstSettingsConfigurable
import dev.thynanami.idea.typst.isLocalTypstFile
import java.nio.file.Path

class TypstLspServerSupportProvider : LspIntegrationProvider, PluginAware {
    private lateinit var pluginPath: Path

    override fun setPluginDescriptor(pluginDescriptor: PluginDescriptor) {
        pluginPath = pluginDescriptor.pluginPath
    }

    override fun fileOpened(project: Project, file: VirtualFile, clientStarter: LspIntegrationProvider.LspClientStarter) {
        if (file.isLocalTypstFile()) {
            clientStarter.ensureClientStarted(TinymistLanguageServerDescriptor(TinymistBinary.resolve(pluginPath), project))
        }
    }

    override fun createWidgetItem(lspClient: LspClient, currentFile: VirtualFile?): LspClientWidgetItem =
        object : LspClientWidgetItem(lspClient, currentFile, TYPST_ICON, TypstSettingsConfigurable::class.java) {
            override val widgetActionText = "Tinymist"
        }
}

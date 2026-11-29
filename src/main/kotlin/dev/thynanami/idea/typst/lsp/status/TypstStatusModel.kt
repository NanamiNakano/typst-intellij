package dev.thynanami.idea.typst.lsp.status

import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.vfs.VirtualFile
import dev.thynanami.idea.typst.lsp.TinymistCompileStatus
import dev.thynanami.idea.typst.lsp.TypstLspClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.DurationUnit.MILLISECONDS
import kotlin.time.toDuration

@Service(Service.Level.PROJECT)
class TypstStatusModel(private val scope: CoroutineScope) {
    private val state = MutableStateFlow(StatusState())

    fun serverStarted(client: TypstLspClient) {
        state.update { StatusState(owner = client, selectedPath = it.selectedPath) }
    }

    fun serverStopped(client: TypstLspClient) {
        state.update { current ->
            if (current.owner === client) StatusState(selectedPath = current.selectedPath) else current
        }
    }

    fun fileSelected(file: VirtualFile?) {
        state.update { current ->
            if (current.selectedPath == file?.path) current
            else current.copy(selectedPath = file?.path, status = null)
        }
    }

    fun update(client: TypstLspClient, status: TinymistCompileStatus) {
        state.update { current ->
            if (current.owner === client) current.copy(status = status) else current
        }
    }

    @OptIn(FlowPreview::class)
    fun observe(refreshRequests: Flow<Unit>, onUpdate: (TinymistCompileStatus?) -> Unit): Job =
        scope.launch(Dispatchers.EDT) {
            merge(
                state.map { it.status },
                // Like the platform's editor widgets, wait for asynchronous editor selection to settle.
                refreshRequests.debounce(300.toDuration(MILLISECONDS)).map { state.value.status },
            ).collect(onUpdate)
        }

    private data class StatusState(
        val owner: TypstLspClient? = null,
        val selectedPath: String? = null,
        val status: TinymistCompileStatus? = null,
    )
}

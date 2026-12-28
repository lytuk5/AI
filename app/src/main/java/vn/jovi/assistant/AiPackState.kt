package vn.jovi.assistant

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*

internal enum class PackIssue { WRONG_FILE, SPACE, ACCESS, REMOVAL }

/** Scoped to the AI chat view model. Reading a chosen document survives a rotation. */
internal class AiPackState(private val app: Application, private val scope: CoroutineScope) {
    var installed by mutableStateOf(LocalLanguageModel.hasPack(app))
        private set
    var issue by mutableStateOf<PackIssue?>(null)
        private set
    var percent by mutableStateOf<Int?>(null)
        private set
    val working get() = percent != null
    private var task: Job? = null

    fun ready() { installed = true; issue = null }
    fun missing() { installed = false }
    fun cancel() { task?.cancel() }

    fun change(source: Uri?) {
        if (working || (source != null && !BuildConfig.LITE)) return
        issue = null
        percent = 0
        task = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (source == null) LocalLanguageModel.removePack(app)
                    else LocalLanguageModel.importPack(app, source) { value ->
                        launch(Dispatchers.Main) { percent = value }
                    }
                }
                installed = source != null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                issue = when {
                    source == null -> PackIssue.REMOVAL
                    e is StorageLimit -> PackIssue.SPACE
                    e is WrongModel -> PackIssue.WRONG_FILE
                    else -> PackIssue.ACCESS
                }
            } finally {
                if (source == null || !isActive) installed = LocalLanguageModel.hasPack(app)
                percent = null
            }
        }
    }
}

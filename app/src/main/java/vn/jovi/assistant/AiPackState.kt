package vn.jovi.assistant

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*

internal enum class PackIssue { WRONG_FILE, SPACE, ACCESS, REMOVAL }

/** The file picker targets one slot. A failed or cancelled import never
 * changes the selected model. No user question is written to preferences. */
internal class AiPackState(private val app: Application, private val scope: CoroutineScope) {
    private val prefs = app.getSharedPreferences("local_ai_model", 0)
    private var prepared by mutableStateOf(QwenProfile.entries.filter { LocalLanguageModel.hasPack(app, it) }.toSet())
    var active by mutableStateOf(QwenProfile.parse(prefs.getString("size", null)).takeIf { it in prepared } ?: QwenProfile.SMALL)
        private set
    var target by mutableStateOf(active)
        private set
    val installed get() = active in prepared
    val available get() = target in prepared
    var issue by mutableStateOf<PackIssue?>(null)
        private set
    var percent by mutableStateOf<Int?>(null)
        private set
    var removing by mutableStateOf(false)
        private set
    val working get() = percent != null
    private var task: Job? = null

    fun ready() { prepared = prepared + active; issue = null }
    fun missing() { prepared = prepared - active }
    fun cancel() { if (!removing) task?.cancel() }
    fun browse(profile: QwenProfile) {
        if (!working) { target = profile; issue = null }
    }

    private fun activate(profile: QwenProfile) {
        active = profile
        prefs.edit().putString("size", profile.label).apply()
    }

    fun select() {
        if (!working && (available || target.bundled(BuildConfig.LITE))) activate(target)
    }

    fun change(source: Uri?) {
        if (working || (source != null && target.bundled(BuildConfig.LITE))) return
        val choice = target
        issue = null
        removing = source == null
        percent = 0
        task = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (source == null) LocalLanguageModel.removePack(app, choice)
                    else LocalLanguageModel.importPack(app, source, choice) { value ->
                        launch(Dispatchers.Main) { percent = value }
                    }
                }
                if (source != null) activate(choice)
                else if (active == choice) activate(QwenProfile.SMALL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) issue = when {
                    source == null -> PackIssue.REMOVAL
                    e is StorageLimit -> PackIssue.SPACE
                    e is WrongModel -> PackIssue.WRONG_FILE
                    else -> PackIssue.ACCESS
                }
            } finally {
                prepared = if (LocalLanguageModel.hasPack(app, choice)) prepared + choice else prepared - choice
                percent = null
                removing = false
            }
        }
    }
}

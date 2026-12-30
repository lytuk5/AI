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
    private var damaged by mutableStateOf(emptySet<QwenProfile>())
    private val candidates get() = if (BuildConfig.LITE) prepared else prepared + QwenProfile.SMALL
    // Earlier builds persisted only user-selected sizes. Preserve those as manual choices.
    var automatic by mutableStateOf(!prefs.contains("size"))
        private set
    var active by mutableStateOf(if (automatic) candidates.minByOrNull { it.bytes } ?: QwenProfile.SMALL
        else QwenProfile.parse(prefs.getString("size", null)))
        private set
    var target by mutableStateOf(active)
        private set
    val installed get() = active in prepared
    val available get() = target in prepared
    val needsRepair get() = target in damaged
    val canRemove get() = available || needsRepair
    var canGenerate = false
        private set
    private var status by mutableStateOf<AiResources?>(null)
    val recommendation get() = status?.recommend(candidates)
    val hasCandidate get() = candidates.isNotEmpty()
    val canLoadTarget get() = status?.permits(target, cold = true, automatic = false) != false
    var issue by mutableStateOf<PackIssue?>(null)
        private set
    var percent by mutableStateOf<Int?>(null)
        private set
    var removing by mutableStateOf(false)
        private set
    val working get() = percent != null
    private var task: Job? = null

    /** Called once when routing a turn, before falling back to offline references. */
    fun forTurn(session: AiModelSession): QwenProfile {
        session.automatic = automatic
        val choice = AiResources.read(app).choose(candidates, active.takeUnless { automatic },
            session.warmProfile, session.failedProfile)
        active = choice.profile
        canGenerate = choice.canGenerate
        return choice.profile
    }

    fun ready() { prepared = prepared + active; issue = null }
    fun missing() {
        // A same-size file that failed SHA verification must remain removable. Never
        // reselect it after a failed replacement merely because the length matches.
        if (active in prepared && LocalLanguageModel.hasPack(app, active)) damaged = damaged + active
        prepared = prepared - active
    }
    fun cancel() { if (!removing) task?.cancel() }
    fun browse(profile: QwenProfile) {
        if (!working) {
            status = AiResources.read(app)
            target = profile
            issue = null
        }
    }

    private fun activate(profile: QwenProfile) {
        automatic = false
        active = profile
        prefs.edit().putString("size", profile.label).apply()
    }

    fun selectAutomatic() {
        if (working) return
        status = AiResources.read(app)
        automatic = true
        active = recommendation ?: candidates.minByOrNull { it.bytes } ?: QwenProfile.SMALL
        target = active
        prefs.edit().remove("size").apply()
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
                damaged = damaged - choice
                prepared = if (source != null) prepared + choice else prepared - choice
                status = AiResources.read(app)
                if (automatic) active = recommendation ?: candidates.minByOrNull { it.bytes } ?: QwenProfile.SMALL
                else if (source != null) activate(choice)
                else if (active == choice) selectAutomatic()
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
                if (!LocalLanguageModel.hasPack(app, choice)) {
                    prepared = prepared - choice
                    damaged = damaged - choice
                } else if (choice !in damaged) prepared = prepared + choice
                percent = null
                removing = false
            }
        }
    }
}

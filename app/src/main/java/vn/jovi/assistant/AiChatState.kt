package vn.jovi.assistant

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

internal enum class AiIssue { MISSING, SPACE, MEMORY, THERMAL, DEVICE, SHORTEN, ENGINE, EMPTY, STOPPED, TIMEOUT }

internal class AiChatState(app: Application) : AndroidViewModel(app) {
    private val assistant = AssistantProfile.clean(AssistantProfile.name(app)).ifBlank { "Jovi" }
    var draft by mutableStateOf("")
        private set
    var history by mutableStateOf(emptyList<AiExchange>())
        private set
    var pending by mutableStateOf("")
        private set
    var partial by mutableStateOf("")
        private set
    var error by mutableStateOf<AiIssue?>(null)
        private set
    var useContext by mutableStateOf(true)
        private set
    val busy get() = pending.isNotEmpty()
    val pack = AiPackState(app, viewModelScope)
    val canSend get() = !busy && !pack.working && AiPrompt.hasQuestion(draft)

    fun changeContext(enabled: Boolean) {
        if (busy || enabled == useContext) return
        useContext = enabled
        if (!enabled) {
            history = AiPrompt.forgetContext(history)
            releaseModel()
        }
    }
    private var job: Job? = null
    private var session = AiModelSession()
    private var sequence = 0L

    fun releaseModel() {
        LocalLanguageModel.release(session)
        session = AiModelSession()
    }

    fun edit(text: String) {
        if (busy) return
        draft = text
        error = null
    }

    fun send(vi: Boolean) {
        if (!canSend) return
        val id = ++sequence
        val question = draft.trim()
        val remember = useContext
        val context = history
        val owner = session
        pending = question
        draft = ""
        error = null
        partial = ""
        job = viewModelScope.launch {
            try {
                val notice = withContext(Dispatchers.Default) {
                    QuickAnswer.reply(question, vi) ?: AiPrompt.capabilityReply(question, vi, assistant)
                }
                val answer = if (notice != null) AiExchange(question, notice) else withTimeout(180_000L) {
                    streamReply({ if (id == sequence) partial = it }) { update ->
                        LocalLanguageModel.answer(getApplication(), owner, context, question, vi, remember, update)
                    }
                }
                if (id == sequence) {
                    // Keep device limitations out of generative prompts.
                    val next = withContext(Dispatchers.Default) {
                        AiPrompt.record(context, answer, remember && notice == null)
                    }
                    if (id == sequence) {
                        history = next
                        if (notice == null) pack.ready()
                    }
                }
            } catch (_: TimeoutCancellationException) {
                if (id == sequence) error = AiIssue.TIMEOUT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e !is Exception && e !is LinkageError && e !is OutOfMemoryError) throw e
                if (id == sequence) error = when (e) {
                    is MissingModel -> AiIssue.MISSING.also { pack.missing() }
                    is StorageLimit -> AiIssue.SPACE
                    is ThermalLimit -> AiIssue.THERMAL
                    is MemoryLimit, is OutOfMemoryError -> AiIssue.MEMORY
                    is CpuLimit, is LinkageError -> AiIssue.DEVICE
                    is PromptLimit -> AiIssue.SHORTEN
                    is EmptyReply -> AiIssue.EMPTY
                    else -> AiIssue.ENGINE
                }
                if (BuildConfig.DEBUG) android.util.Log.w("JoviLocal",e.javaClass.simpleName)
            } finally {
                if (id == sequence) {
                    if (error!=null) draft = question
                    pending = ""
                    partial = ""
                }
            }
        }
    }

    fun stop() = stopTurn(AiIssue.STOPPED)

    fun memoryCritical() = stopTurn(AiIssue.MEMORY)

    private fun stopTurn(reason: AiIssue) {
        sequence++
        job?.cancel()
        job = null
        if (busy) {
            draft = pending
            error = reason
        }
        pending = ""
        partial = ""
        releaseModel()
    }
    fun reset() {
        stop()
        draft = ""
        history = emptyList()
        error = null
    }
    override fun onCleared() {
        pack.cancel()
        reset()
    }
}

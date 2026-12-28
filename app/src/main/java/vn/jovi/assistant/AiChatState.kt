package vn.jovi.assistant

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

internal enum class AiIssue { MISSING, SPACE, DEVICE, SHORTEN, ENGINE, EMPTY, STOPPED, TIMEOUT }

internal class AiChatState(app: Application) : AndroidViewModel(app) {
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
        if (!busy) useContext = enabled
    }
    private var job: Job? = null
    private var idle: Job? = null
    private var sequence = 0L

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
        val context = if (remember) history else emptyList()
        idle?.cancel()
        pending = question
        draft = ""
        error = null
        partial = ""
        job = viewModelScope.launch {
            try {
                val notice = QuickAnswer.reply(question, vi) ?: AiPrompt.capabilityReply(question, vi)
                val answer = if (notice != null) AiExchange(question, notice) else withTimeout(180_000L) {
                    withContext(Dispatchers.Default) {
                        LocalLanguageModel.answer(getApplication(),context,question,vi) {
                            withContext(Dispatchers.Main) { if (id == sequence) partial = it }
                        }
                    }
                }
                if (id == sequence) {
                    // Keep device limitations out of generative prompts.
                    history = history.takeLast(19) + answer.copy(useAsContext = remember && notice == null)
                    if (notice == null) pack.ready()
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
                    idle = viewModelScope.launch(Dispatchers.IO) {
                        delay(60_000)
                        LocalLanguageModel.release()
                    }
                }
            }
        }
    }

    fun stop() {
        sequence++
        job?.cancel()
        idle?.cancel()
        job = null
        idle = null
        if (busy) {
            draft = pending
            error = AiIssue.STOPPED
        }
        pending = ""
        partial = ""
        CoroutineScope(Dispatchers.IO).launch { LocalLanguageModel.release() }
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

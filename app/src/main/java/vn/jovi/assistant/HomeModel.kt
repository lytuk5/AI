package vn.jovi.assistant

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch


data class Turn(val question:String, val answer:String, val time:Long=System.currentTimeMillis(), val speaker:String="Jovi")
data class HomeState(
    val profile:AssistantProfile, val status:String="", val mode:String="idle",
    val transcript:String="", val turns:List<Turn> = emptyList(),
    val saved:List<Turn> = emptyList(), val page:Int=0,
    val online:Boolean=false, val language:String="", val error:Boolean=false,
    val wakeName:String="Jovi", val wakeStatus:Int=R.string.wake_inactive
) {
    val busy get() = mode != "idle"
    val tab get() = when (page) {
        4 -> 3 // Profile belongs to Settings.
        5 -> 1 // History is shown over Chat.
        6 -> 2 // Driving is opened from Tools.
        else -> page
    }
}

class HomeModel(app:Application): AndroidViewModel(app) {
    private val store=ChatStore(app)
    // Complete pending deletions even when Android destroys the originating screen.
    // All instances share one queue so that a cold read cannot race an older write.
    private companion object {
        val io = Executors.newSingleThreadExecutor { Thread(it, "Jovi history") }
    }
    private val mutable=MutableStateFlow(HomeState(AssistantProfile.read(app)))
    val state=mutable.asStateFlow()
    // Memory only. Retain across tab switches and rotation, never in saved state or the archive.
    var draft by androidx.compose.runtime.mutableStateOf("")
    private var profileEdit by androidx.compose.runtime.mutableStateOf<AssistantProfile?>(null)
    var profileDraft: AssistantProfile
        get() = profileEdit ?: ui.profile
        set(value) { profileEdit = value }
    private var serial=0
    private val ui get()=mutable.value
    init {
        if (ui.profile.keepHistory) load() else clearArchive()
    }

    private fun load() = enqueue { store.read() }
    private fun clearArchive() = enqueue { store.clear(); emptyList() }

    private fun enqueue(operation: () -> List<Turn>) {
        val ticket = ++serial
        io.execute {
            val result = runCatching(operation)
            viewModelScope.launch {
                if (ticket == serial) {
                    mutable.value = ui.copy(saved = result.getOrNull() ?: ui.saved, error = result.isFailure)
                }
            }
        }
    }

    fun page(value:Int) {
        if (value != 4) profileEdit = null
        // Recheck the seven-day window before showing cached rows, even if disk access fails.
        val reading = value == 5 && ui.profile.keepHistory
        mutable.value = ui.copy(page = value, saved = if (reading) ChatStore.recent(ui.saved) else ui.saved)
        if (reading) load()
    }
    fun refresh(){
        val app=getApplication<Application>()
        mutable.value=ui.copy(online=QuestionSettings.onlineEnabled(app),
            language=if(VoicePack.selected(app)==VoicePack.VI) "Tiếng Việt" else "English")
    }
    fun wakeState(name:String, status:Int) {
        if (ui.wakeName != name || ui.wakeStatus != status) mutable.value=ui.copy(wakeName=name, wakeStatus=status)
    }
    fun save(profile:AssistantProfile){
        val clear=ui.profile.keepHistory && !profile.keepHistory
        mutable.value=ui.copy(profile=profile.save(getApplication()))
        if(clear) clearHistory()
    }
    fun notice(text:String,mode:String="idle") {
        // Repeated partial recognition results can arrive many times per second.
        if (ui.status != text || ui.mode != mode) mutable.value = ui.copy(status = text, mode = mode)
    }
    fun heard(text:String){
        mutable.value=ui.copy(transcript=if(SensitiveData.privateQuery(text)) "" else text.take(CommandSession.MAX_REQUEST),
            page=if(ui.page==6) 6 else 1,mode="thinking",status="")
    }
    fun answer(text:String,spoken:Boolean,persist:Boolean) {
        val item = Turn(ui.transcript, text.take(6000), speaker = ui.profile.assistant)
        val save = ui.profile.keepHistory && persist && item.question.isNotBlank() &&
            QuestionRoute.classify(item.question) == QuestionRoute.ONLINE
        mutable.value=ui.copy(turns=(ui.turns+item).takeLast(40),
            status=item.answer,mode=if(spoken) "speaking" else "idle",transcript="")
        if (save) enqueue { store.update { it + item } }
    }

    fun recall(query:String):String {
        val app=getApplication<Application>()
        if(!ui.profile.keepHistory) return app.getString(R.string.memory_off)
        val rows=ChatStore.recent(ui.saved)
        val index=Recall.best(query,rows)
        val item=rows.getOrNull(index) ?: return app.getString(R.string.memory_empty)
        val date=java.text.DateFormat.getDateInstance().format(java.util.Date(item.time))
        return app.getString(R.string.memory_result,date,item.question,item.answer)
    }

    fun clearHistory() {
        mutable.value = ui.copy(saved = emptyList())
        forgetSession()
        clearArchive()
    }

    fun remove(turn:Turn){
        mutable.value = ui.copy(saved = ChatStore.without(ui.saved, turn),
            turns = ChatStore.without(ui.turns, turn),
            status = if (ui.status == turn.answer) "" else ui.status)
        enqueue { store.update { rows -> ChatStore.without(rows, turn) } }
    }
    fun interrupt(){mutable.value=ui.copy(status="",mode="idle",transcript="")}
    fun forgetSession() {
        draft = ""
        profileEdit = null
        mutable.value = ui.copy(page = if (ui.page == 5) 1 else ui.page,
            status = "", mode = "idle", transcript = "", turns = emptyList())
    }
    fun finishVoice(){if(ui.mode=="speaking")mutable.value=ui.copy(mode="idle")}
}

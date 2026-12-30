package vn.jovi.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager.LayoutParams.*
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.util.Locale

private enum class Source { SUMMARY, LISTEN, MESSAGES, TEXT }
private typealias ThreadPreview = MessageNotifications.SummaryChoice

/** Session state lives only in memory. No transcripts in intents, saved state or chat history. */
internal class RecapState : ViewModel() {
    var text by mutableStateOf("")
    var digest by mutableStateOf<Digest?>(null)
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var warning by mutableStateOf("")
    var source by mutableStateOf("SUMMARY")
    var initialized = false
    var limited by mutableStateOf(false)
    private var job: Job? = null

    fun edit(next: String) {
        limited = next.length > StudyText.LIMIT
        if (limited) return
        job?.cancel()
        busy = false
        digest = null
        failed = false
        warning = ""
        text = next
    }

    fun summarize() {
        if (text.isBlank() || busy || limited) return
        val input = text
        failed = false
        busy = true
        job = viewModelScope.launch {
            try {
                digest = runInterruptible(Dispatchers.Default) { ConversationDigest.summarize(input) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                if (isActive) busy = false
            }
        }
    }
}

class ConversationActivity : ComponentActivity() {
    companion object {
        @JvmStatic fun open(context: Context, source: String) {
            context.startActivity(Intent(context, ConversationActivity::class.java).apply {
                putExtra("source",source)
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    private val state by viewModels<RecapState>()
    private var source: Source
        get() = Source.valueOf(state.source)
        set(value) { state.source = value.name }
    private var mic by mutableStateOf<ConversationMic?>(null)
    private var preview by mutableStateOf("")
    private var started by mutableLongStateOf(0L)
    private var stopping by mutableStateOf(false)
    private var threads by mutableStateOf<List<ThreadPreview>?>(null)
    private var selected by mutableStateOf<ThreadPreview?>(null)
    private var consent by mutableStateOf(false)
    private var showDiscard by mutableStateOf(false)
    private var denied by mutableStateOf(false)
    private var interrupted by mutableStateOf(false)
    private var stale by mutableStateOf(false)
    private var active by mutableStateOf(false)
    private var listenPack by mutableStateOf("")
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        denied = !it
        // The system permission dialog may interrupt the activity. Always ask again before listening.
        if (it && source == Source.LISTEN) consent = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(FLAG_SECURE)
        enableEdgeToEdge()
        if (!state.initialized) {
            source = Source.entries.firstOrNull { it.name == intent.getStringExtra("source") } ?: Source.SUMMARY
            state.initialized = true
        }
        setContent {
            val profile = remember { AssistantProfile.read(this) }
            JoviTheme(this,profile) { if (active) Screen() }
        }
    }

    override fun onResume() {
        super.onResume()
        active = WakeService.canHearCommand(this)
        if (!active) { finish(); return }
        listenPack = if (VoicePack.selected(this) == VoicePack.VI) "Tiếng Việt" else "English"
    }

    override fun onPause() {
        active = false
        consent = false
        showDiscard = false
        if (mic != null) {
            cancelMic()
            interrupted = true
        }
        if (source == Source.MESSAGES) clearSession()
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations) clearSession()
        super.onStop()
    }

    private fun cancelMic() {
        mic?.cancel()
        mic = null
        preview = ""
        stopping = false
        started = 0
        window.clearFlags(FLAG_KEEP_SCREEN_ON)
    }

    private fun clearSession() {
        cancelMic()
        selected = null
        threads = null
        interrupted = false
        stale = false
        state.edit("")
    }

    private fun back() {
        if (source == Source.SUMMARY) finish()
        else if (mic != null || state.text.isNotBlank()) showDiscard = true
        else { clearSession(); source = Source.SUMMARY }
    }

    private fun listen() {
        consent = false
        if (!active || !WakeService.canHearCommand(this) || mic != null) return
        if (!VoicePack.selected(this).available(this)) {
            state.warning = getString(R.string.mini_pack_required)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        denied = false
        interrupted = false
        state.warning = ""
        window.addFlags(FLAG_KEEP_SCREEN_ON)
        mic = ConversationMic(this, { line ->
            preview = ""
            val next = if (state.text.isEmpty()) line else state.text + "\n" + line
            state.edit(next)
            if (state.limited) mic?.stop()
        }, { preview = it }, { started = SystemClock.elapsedRealtime() }, { issue ->
            mic = null
            window.clearFlags(FLAG_KEEP_SCREEN_ON)
            stopping = false
            preview = ""
            started = 0
            state.warning = issue
            if (active && WakeService.canHearCommand(this)) state.summarize()
        })
        mic?.start()
    }

    private fun loadThreads() {
        if (!active) return
        clearSession()
        threads = MessageNotifications.summaryChoices(this)
    }

    private fun select(thread: ThreadPreview) {
        if (!active || threads?.contains(thread) != true) return
        val snapshot = MessageNotifications.summaryFor(this, thread)
        clearSession()
        if (snapshot == null) { stale = true; return }
        selected = thread
        state.edit(snapshot.text())
        state.summarize()
    }

    @Composable private fun Screen() {
        BackHandler { back() }
        val scroll = key(source, state.digest != null) { rememberScrollState() }
        val title = when (source) {
            Source.SUMMARY -> l("Tóm tắt trò chuyện","Conversation summary")
            Source.LISTEN -> l("Nghe trực tiếp","Listen live")
            Source.MESSAGES -> l("Tin nhắn","Messages")
            Source.TEXT -> l("Dán đoạn chat","Paste a chat")
        }
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=18.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick=::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,l("Quay lại","Back"))
                    }
                    Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                    if (state.text.isNotEmpty() && mic == null)
                        TextButton(onClick={ showDiscard = true }) { Text(l("Xóa","Clear")) }
                }
                if (mic != null) Listening()
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical=12.dp),
                       verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    if (source == Source.SUMMARY) {
                        Hint(l("Chọn nội dung để lấy ý chính, việc cần làm và câu hỏi.",
                            "Choose a source to extract key points, tasks and questions."))
                        Option(Icons.Default.PlayArrow,l("Nghe trực tiếp","Listen live"),
                            l("Chuyển lời nói thành chữ trên máy, tối đa 10 phút.","Transcribe on this device for up to 10 minutes.")) { source = Source.LISTEN }
                        Option(Icons.Default.Email,l("Tin nhắn","Messages"),
                            l("Chọn một cuộc trò chuyện từ thông báo được phép.","Pick one conversation from allowed notifications.")) { source = Source.MESSAGES }
                        Option(Icons.Default.Edit,l("Dán đoạn chat","Paste a chat"),
                            l("Dán tin cũ hoặc sửa bản chép lời.","Paste older messages or edit a transcript.")) { source = Source.TEXT }
                        Hint(l("Jovi xử lý trên máy. Rời tiện ích sẽ xóa nội dung. Jovi không lưu âm thanh.",
                               "Processed on this device. Leaving clears your session. Jovi saves no audio."))
                    } else {
                        if (state.warning.isNotBlank()) Hint(state.warning)
                        if (state.failed) Hint(l("Chưa tóm tắt được. Hãy thử một đoạn ngắn hơn.","Try summarizing a shorter passage."))
                        if (state.limited) {
                            Hint(l("Vượt 60.000 ký tự. Nội dung trước đó vẫn còn. Hãy chia nhỏ đoạn chat.",
                                   "Over 60,000 characters. Your previous text is unchanged. Try a smaller section."))
                            if (state.text.isNotBlank() && mic == null && !state.busy) {
                                OutlinedButton(onClick = { state.limited = false; state.summarize() }) {
                                    Text(l("Tóm tắt phần đã giữ", "Summarize retained text"))
                                }
                            }
                        }
                        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        selected?.let { Text(it.label(),fontWeight=FontWeight.Bold) }
                        state.digest?.let { DigestCards(it) }
                        when (source) {
                            Source.LISTEN -> Live()
                            Source.MESSAGES -> Notifications()
                            Source.TEXT -> Editor()
                            else -> Unit
                        }
                    }
                }
            }
        }
        if (showDiscard) Confirm(l("Xóa phiên này?","Clear this session?"),
            l("Jovi sẽ dừng nghe và xóa cả văn bản lẫn bản tóm tắt.","Listening will stop. Text and summary will be cleared."),
            l("Xóa phiên","Clear session"),{showDiscard=false}) {
                showDiscard=false
                clearSession()
                source=Source.SUMMARY
            }
        if (consent) Confirm(l("Mọi người đã đồng ý chưa?","Does everyone agree?"),
            l("Chỉ nghe khi mọi người đã đồng ý. Mic sẽ bật tối đa 10 phút. Rời màn hình sẽ dừng nghe. Jovi không ghi âm cuộc gọi.",
              "Listen only with everyone's consent. The mic runs for up to 10 minutes and stops when you leave. No call recording."),
            l("Đã đồng ý, bắt đầu","Everyone agrees, start"),{consent=false},::listen)
    }

    @Composable private fun Listening() {
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(started) {
            while (started > 0) { now = SystemClock.elapsedRealtime(); delay(1000) }
        }
        val sec = ((now-started)/1000).coerceAtLeast(0)
        Text(when {
            stopping -> l("Đang dừng…","Stopping…")
            started == 0L -> l("Đang chuẩn bị mic…","Preparing microphone…")
            else -> l("Đang nghe","Listening")+" · "+String.format(Locale.ROOT,"%02d:%02d / 10:00",sec/60,sec%60)
        },fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
        Button(onClick={stopping=true; mic?.stop()},enabled=!stopping,modifier=Modifier.fillMaxWidth()) {
            Text(l("Dừng và tóm tắt","Stop and summarize"))
        }
    }

    @Composable private fun Live() {
        if (mic != null) {
            Hint(l("Đang chép lời trên máy","Transcribing on this device")+" · "+listenPack)
            Text((state.text.takeLast(700)+"\n"+preview).trim())
            TextButton(onClick={showDiscard=true}) { Text(l("Hủy phiên","Cancel session")) }
            return
        }
        if (interrupted) Hint(l("Đã ngừng nghe. Kiểm tra phần đã chép trước khi tiếp tục.","Listening stopped. Check the transcript before continuing."))
        if (denied) {
            Hint(l("Cần quyền mic để nghe. Bạn vẫn có thể dán đoạn chat.","Allow microphone access to listen, or paste a chat."))
            TextButton(onClick={
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:$packageName".toUri()))
            }) { Text(l("Cài đặt ứng dụng","App settings")) }
        }
        Hint(l("Mic chỉ nghe trên màn hình này. Tối đa 10 phút mỗi lần. Hãy kiểm tra tên riêng và số liệu.",
               "Up to 10 minutes per session on this screen. Check names and numbers."))
        OutlinedButton(onClick={VoicePack.choose(this) {
            listenPack=if (VoicePack.selected(this)==VoicePack.VI) "Tiếng Việt" else "English"
        }}) { Text(l("Ngôn ngữ","Language")+" · "+listenPack) }
        Button(onClick={
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) consent=true
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        },enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {
            Text(if(state.text.isBlank()) l("Bắt đầu nghe","Start listening") else l("Nghe tiếp","Continue listening"))
        }
        if (state.text.isNotEmpty()) Editor()
    }

    @Composable private fun Editor() {
        val focus=LocalFocusManager.current
        if (source == Source.TEXT) Hint(l("Mỗi tin nhắn một dòng. Giữ tên người gửi nếu có. Nội dung sẽ bị xóa khi rời tiện ích.",
            "Put each message on a new line. Keep sender names if available. Leaving clears this text."))
        OutlinedTextField(value=state.text,onValueChange=state::edit,
            label={Text(l("Nội dung trò chuyện","Conversation text"))},
            modifier=Modifier.fillMaxWidth(),minLines=5,maxLines=10,
            supportingText={ Text(state.text.length.toString()+" / 60 000") })
        Button(onClick={focus.clearFocus(); state.summarize()},enabled=state.text.isNotBlank() && !state.busy && !state.limited,
            modifier=Modifier.fillMaxWidth()) { Text(l("Tóm tắt","Summarize")) }
    }

    @Composable private fun Notifications() {
        val thread = selected
        if (thread != null) {
            LaunchedEffect(thread) {
                while (isActive && active) {
                    if (MessageNotifications.summaryFor(this@ConversationActivity, thread)?.text() != state.text) {
                        clearSession()
                        stale=true
                        break
                    }
                    delay(2500)
                }
            }
            Hint(l("Chỉ gồm nội dung còn trong thông báo này.","Only the text available in this notification is included."))
            OutlinedButton(onClick=::loadThreads) { Text(l("Chọn cuộc trò chuyện khác","Choose another chat")) }
            return
        }
        if (stale) Hint(l("Thông báo đã đổi hoặc quyền đã bị thu hồi. Hãy chọn lại.","Notification or access changed. Choose again."))
        Hint(l("Jovi chỉ dùng tin còn trong thông báo của ứng dụng bạn cho phép. Tin nhạy cảm có thể bị bỏ qua. Để đọc tin cũ, hãy dán đoạn chat.",
               "Only active notifications from allowed apps are available. Sensitive messages may be omitted. Paste a chat for older messages."))
        Button(onClick=::loadThreads,modifier=Modifier.fillMaxWidth()) {
            Text(if(threads==null) l("Chọn thông báo","Choose notification") else l("Làm mới","Refresh"))
        }
        threads?.let { options ->
            if (options.isNotEmpty()) LaunchedEffect(options) {
                // Do not leave labels visible after listener access is revoked.
                while (isActive && active) {
                    delay(2500)
                    if (!MessageNotifications.choicesCurrent(options)) {
                        clearSession()
                        stale = true
                        break
                    }
                }
            }
            if (options.isEmpty()) Hint(l("Không có tin phù hợp. Kiểm tra quyền thông báo và quyền Tin nhắn cho từng ứng dụng.",
                "No eligible messages. Check notification access and the Messages permission for each app."))
            options.forEachIndexed { index,item ->
                Option(Icons.Default.Email,item.label(),l("Thông báo ","Notification ")+(index+1)) { select(item) }
            }
        }
        OutlinedButton(onClick={source=Source.TEXT; clearSession()}) {Text(l("Dán đoạn chat","Paste a chat"))}
        TextButton(onClick={runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure {state.warning=getString(R.string.intelligence_unavailable)} }) {
            Text(l("Quyền truy cập thông báo","Notification access"))
        }
        Hint(l("Trong Jovi, vào Cài đặt → Quyền đọc và điều khiển → Đọc và trả lời thông báo tin nhắn để chọn ứng dụng.",
            "In Jovi, open Settings → Reading and control permissions → Read and reply to message notifications to choose apps."))
    }
}

@Composable private fun Hint(text:String) {
    Text(text,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
}

@Composable private fun Option(icon:ImageVector,title:String,body:String,action:()->Unit) {
    Surface(onClick=action,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(start=14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(title,fontWeight=FontWeight.SemiBold)
                Hint(body)
            }
        }
    }
}

@Composable private fun Confirm(title:String,body:String,yes:String,dismiss:()->Unit,confirm:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text(title)},text={Text(body)},
        confirmButton={TextButton(onClick=confirm){Text(yes)}},
        dismissButton={TextButton(onClick=dismiss){Text(l("Hủy","Cancel"))}})
}

@Composable internal fun DigestCards(digest: Digest) {
    val groups=listOf(l("Ý chính","Key points") to digest.highlights,
        l("Việc cần theo dõi","Follow-ups") to digest.followUps,
        l("Câu hỏi","Questions") to digest.questions)
    if (digest.filtered) Hint(l("Đã bỏ qua một số nội dung có thể nhạy cảm hoặc quá dài.",
        "Some potentially sensitive or long passages were omitted."))
    if (groups.all { it.second.isEmpty() }) {
        Hint(l("Chưa có đủ nội dung phù hợp để tóm tắt.","There is not enough suitable text to summarize."))
        return
    }
    groups.forEach { (title,points) ->
        if (points.isNotEmpty()) Surface(shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Text(title,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary,
                    modifier=Modifier.semantics { heading() })
                points.forEach { Text("• "+it) }
            }
        }
    }
    Hint(l("Trích từ nội dung gốc. Hãy kiểm tra trước khi sử dụng.","Selected excerpts. Check against the original before using."))
}

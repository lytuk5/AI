package vn.jovi.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.launch

/** Separate private chat. Generated text has no route to the device command interpreter. */
class AiChatActivity : ComponentActivity() {
    private val state by viewModels<AiChatState>()
    private var mic by mutableStateOf<VoiceInput?>(null)
    private var issue by mutableStateOf("")
    private var reading by mutableStateOf(false)
    private lateinit var speech: SpokenFeedback
    private var resumed = false
    private var packDialog by mutableStateOf(false)
    private val document = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !state.busy && !isFinishing) {
            state.pack.change(uri)
            packDialog = true
        }
    }
    private val requestMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        issue = getString(if (it) R.string.ai_mic_ready else R.string.ai_mic_denied)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        speech = SpokenFeedback(this)
        enableEdgeToEdge()
        setContent {
            val profile = remember { AssistantProfile.read(this) }
            JoviTheme(this,profile) { Screen(profile) }
        }
    }
    override fun onResume() {
        super.onResume()
        resumed = WakeService.canHearCommand(this)
        if (!resumed) finish()
    }
    private fun quiet() {
        mic?.close()
        mic = null
        reading = false
        speech.stop()
    }
    override fun onPause() {
        resumed = false
        quiet()
        super.onPause()
    }
    override fun onStop() {
        if (!isChangingConfigurations) {
            if (isFinishing) state.reset() else state.stop()
        }
        super.onStop()
    }
    override fun onDestroy() {
        speech.destroy()
        super.onDestroy()
    }
    private fun dictate() {
        quiet()
        if (!resumed || state.busy || state.pack.working) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestMic.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        issue = ""
        val session = VoiceInput(this,false)
        mic = session
        session.listen({}, { phrase ->
            if (resumed && mic === session) {
                mic = null
                state.edit((state.draft.trimEnd() + " " + phrase).trim())
            }
        }, { error -> if (mic === session) { mic = null; issue = error } })
    }

    @Composable private fun Screen(profile: AssistantProfile) {
        val s = state
        val vi = l("vi","en") == "vi"
        val colors = MaterialTheme.colorScheme
        val scroll = rememberLazyListState()
        val focus = LocalFocusManager.current
        val scope = rememberCoroutineScope()
        var confirm by rememberSaveable { mutableStateOf(false) }
        val pack = s.pack
        val needPack = BuildConfig.LITE && !pack.installed
        fun openStorage() {
            quiet()
            issue = ""
            focus.clearFocus()
            packDialog = true
        }
        val canClear = s.history.isNotEmpty() || s.busy || s.draft.isNotEmpty() || mic!=null
        fun send() {
            if (!s.canSend || mic!=null || !resumed || !WakeService.canHearCommand(this@AiChatActivity)) return
            quiet()
            issue = ""
            focus.clearFocus()
            s.send(vi)
        }
        LaunchedEffect(s.history.size,s.pending,s.partial) {
            if (s.busy || s.history.isNotEmpty()) {
                val last = if (s.busy) s.history.size else s.history.lastIndex
                if (s.partial.isEmpty() || (!scroll.isScrollInProgress && scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index==last))
                    scroll.scrollToItem(last, 10000)
            }
        }
        Surface(Modifier.fillMaxSize(),color=colors.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=680.dp).fillMaxSize().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={finish()}) { Icon(Icons.AutoMirrored.Filled.ArrowBack,l("Quay lại","Back")) }
                    Column(Modifier.weight(1f)) {
                        Text(l("Trò chuyện AI","AI chat"),fontSize=21.sp,fontWeight=FontWeight.Bold)
                        Text(if (needPack) l("Bản gọn","Lite") else l("Trên máy","On device")+" · Qwen3 0.6B",
                            color=colors.primary,fontSize=12.sp)
                    }
                    IconButton(onClick={openStorage()}, enabled=!s.busy) {
                        Icon(Icons.Default.Settings, l("Quản lý mô hình AI", "Manage AI model"))
                    }
                    TextButton(onClick={ if (canClear) {quiet();confirm=true} },enabled=canClear) {
                        Icon(Icons.Default.Add,null)
                        Text(l("Chat mới","New chat"))
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,
                    verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=12.dp)) {
                    if (!s.busy && s.history.isEmpty()) item {
                        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(profile.greeting(vi)+"!",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                            if (needPack) {
                                Text(l("Hỏi giờ, ngày hoặc tính nhanh ngay tại đây. Để trò chuyện tự do, hãy nạp tệp mô hình Qwen3.",
                                    "Ask for the time, date or a calculation. Import Qwen3 for general chat."))
                                Button(onClick={openStorage()}, modifier=Modifier.fillMaxWidth()) {
                                    Text(l("Nạp mô hình AI", "Import AI model"))
                                }
                            } else Text(l("Bạn có thể hỏi tiếp về câu vừa trả lời. Chat AI không điều khiển điện thoại.",
                                "Ask follow-up questions. AI chat cannot control your phone."))
                            val prompts = if (needPack) listOf(
                                l("Bây giờ là mấy giờ?", "What time is it?"),
                                l("Hôm nay ngày mấy?", "What is the date today?"),
                                "125 × 8"
                            ) else listOf(
                                l("Thủ đô của Việt Nam là gì?","What is the capital of Vietnam?"),
                                l("Gợi ý 3 cách học tiếng Anh mỗi ngày.","Suggest three ways to practice English every day."),
                                l("Viết lời chúc sinh nhật ngắn cho bạn thân.","Write a short birthday wish for a close friend.")
                            )
                            for (prompt in prompts) {
                                OutlinedButton(onClick={s.edit(prompt);issue=""},enabled=mic==null,
                                    shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()) { Text(prompt) }
                            }
                            Text(l("Quay lại sẽ xóa phiên chat. Khi tắt ngữ cảnh, mỗi câu được trả lời riêng.",
                                "Back clears this chat. Turn context off to ask independent questions.") +
                                if (!pack.installed) l(" Chuẩn bị AI cần khoảng 560 MB trống.", " AI setup needs about 560 MB free.") else "",
                                color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    items(s.history) { pair ->
                        Exchange(pair.question,pair.answer,pair.capped,false,profile.assistant) {
                            if (reading) quiet() else {
                                quiet()
                                if (speech.availableVoices().isEmpty()) issue=getString(R.string.ai_no_voice)
                                else {
                                    issue=""
                                    reading=true
                                    speech.say(pair.answer.replace("**","")) { reading=false }
                                }
                            }
                        }
                    }
                    if (s.busy) item {
                        Exchange(s.pending,s.partial,false,true,profile.assistant) {}
                    }
                }
                if (!s.busy && mic == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween,
                        verticalAlignment=Alignment.CenterVertically) {
                        FilterChip(selected=s.useContext, onClick={s.changeContext(!s.useContext)},
                            modifier=Modifier.weight(1f,fill=false),
                            label={Text(if(s.useContext) l("Ngữ cảnh · tối đa 4 lượt","Context · up to 4 turns")
                                else l("Ngữ cảnh tắt","Context off"))})
                        if (s.history.isNotEmpty() && s.draft.isEmpty()) {
                            TextButton(onClick={quiet();issue="";s.edit(s.history.last().question)}) {
                                Text(l("Sửa câu hỏi","Edit question"))
                            }
                        }
                    }
                }
                val warning = when(s.error) {
                    AiIssue.MISSING -> l("Cần nạp mô hình Qwen3 để trả lời câu này.", "Import Qwen3 to answer this question.")
                    AiIssue.SPACE -> l("Hãy giải phóng ít nhất 560 MB rồi thử lại.","Free at least 560 MB and try again.")
                    AiIssue.DEVICE -> l("Cần Android 64 bit hỗ trợ ARM64 hoặc x86-64.","Requires 64-bit Android on ARM64 or x86-64.")
                    AiIssue.SHORTEN -> l("Câu hỏi quá dài với mô hình này. Hãy rút ngắn.","Too many tokens. Shorten your question.")
                    AiIssue.EMPTY -> l("Jovi chưa có câu trả lời. Bạn thử diễn đạt lại câu hỏi nhé.","No answer was generated. Try rephrasing your question.")
                    AiIssue.ENGINE -> l("Không chạy được mô hình. Đóng bớt ứng dụng rồi thử lại.","Could not run the model. Close other apps and retry.")
                    AiIssue.STOPPED -> l("Đã dừng. Bạn có thể sửa và gửi lại.","Stopped. Edit and send again.")
                    AiIssue.TIMEOUT -> l("Hết thời gian. Hãy thử câu ngắn hơn.","Timed out. Try a shorter question.")
                    null -> ""
                }
                if (needPack && s.error == AiIssue.MISSING && s.history.isNotEmpty()) {
                    TextButton(onClick={openStorage()}) { Text(l("Nạp mô hình AI", "Import AI model")) }
                }
                if (issue.isNotBlank() || warning.isNotBlank()) Text(issue.ifBlank { warning },color=colors.error,fontSize=13.sp)
                if (s.busy || mic != null) {
                    FilledTonalButton(onClick={quiet();if(s.busy)s.stop()},modifier=Modifier.fillMaxWidth()) {
                        Text(if(s.busy)l("Dừng trả lời","Stop generating") else l("Đang nghe · Dừng","Listening · Stop"))
                    }
                } else {
                    val tooLong=s.draft.length>AiPrompt.MAX_CHARS
                    if (tooLong) Text(l("Tối đa 800 ký tự","Limit of 800 characters"),color=colors.error)
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(vertical=5.dp)){
                        OutlinedTextField(value=s.draft,onValueChange={s.edit(it);issue=""},modifier=Modifier.weight(1f)
                                .onPreviewKeyEvent { event ->
                                    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                                    if (enter && !event.isShiftPressed) {
                                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) send()
                                        true
                                    } else false
                                },
                            shape=RoundedCornerShape(22.dp),maxLines=4,isError=tooLong,
                            placeholder={ Text(l("Hỏi AI","Ask AI")) },
                            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send,autoCorrectEnabled=false),
                            keyboardActions=KeyboardActions(onSend={send()}),
                            trailingIcon={ IconButton(onClick={dictate()}) { Icon(painterResource(R.drawable.ic_ai_mic),l("Nhập bằng giọng nói","Dictate")) } })
                        Spacer(Modifier.width(6.dp))
                        FilledIconButton(onClick={send()},enabled=s.canSend,modifier=Modifier.size(48.dp)){
                            Icon(Icons.AutoMirrored.Filled.Send,l("Gửi","Send"))
                        }
                    }
                }
                Text(l("AI có thể trả lời sai. Hãy kiểm tra thông tin quan trọng.","AI can make mistakes. Verify important facts."),
                    color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(bottom=6.dp))
            }
        }
        }
        if (packDialog || pack.working) {
            PackDialog(pack,
                dismiss = { packDialog = false; if (s.error == AiIssue.MISSING && pack.installed) s.edit(s.draft) },
                pick = { document.launch(arrayOf("*/*")) }
            )
        }
        if (confirm) AlertDialog(onDismissRequest={confirm=false},
            title={Text(l("Bắt đầu chat mới?","Start a new chat?"))},
            text={Text(l("Xóa cuộc trò chuyện và bản nháp hiện tại.","The current chat and draft will be cleared."))},
            confirmButton={TextButton(onClick={s.reset();issue="";confirm=false;scope.launch{scroll.scrollToItem(0)}}) {
                Text(l("Xóa và bắt đầu","Clear and start"))
            }},
            dismissButton={TextButton(onClick={confirm=false}){Text(l("Hủy","Cancel"))}})
    }

    @Composable private fun Exchange(question: String, answer: String, capped: Boolean, generating: Boolean,
                                     name: String, read: () -> Unit) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Surface(Modifier.align(Alignment.End).padding(start=22.dp),shape=RoundedCornerShape(18.dp),color=colors.primaryContainer) {
                Text(question,Modifier.padding(14.dp))
            }
            Text(name+" · AI",color=colors.primary,fontWeight=FontWeight.Bold)
            if (generating && answer.isBlank()) {
                Text(l("Đang chuẩn bị câu trả lời…","Preparing a response…"))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else SelectionContainer {
                val rich = remember(answer) {
                    buildAnnotatedString {
                        var cursor = 0
                        for (match in Regex("""\*\*([^*\n]+)\*\*""").findAll(answer)) {
                            append(answer.substring(cursor,match.range.first))
                            withStyle(SpanStyle(fontWeight=FontWeight.SemiBold)) { append(match.groupValues[1]) }
                            cursor = match.range.last + 1
                        }
                        append(answer.substring(cursor))
                    }
                }
                Text(rich,lineHeight=24.sp)
            }
            if (capped) Text(l("Câu trả lời đã được rút ngắn. Hãy hỏi thêm về ý cần làm rõ.","Reply shortened. Ask about a specific point."),color=colors.onSurfaceVariant)
            if (!generating) TextButton(onClick=read,enabled=!state.busy && mic==null) {
                Text(if(reading)l("Dừng đọc","Stop reading") else l("Đọc lại","Read aloud"))
            }
        }
    }
}

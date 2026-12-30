package vn.jovi.assistant

import android.Manifest
import android.content.ComponentCallbacks2
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.launch

/** Separate private chat. Generated text has no route to the device command interpreter. */
class AiChatActivity : ComponentActivity() {
    private val state by viewModels<AiChatState>()
    private val memory by lazy { ChatMemorySession(this) }
    private var mic by mutableStateOf<VoiceInput?>(null)
    private var issue by mutableStateOf("")
    private var listening by mutableStateOf(false)
    private var preview by mutableStateOf("")
    private var reading by mutableStateOf<AiExchange?>(null, referentialEqualityPolicy())
    private var speech: SpokenFeedback? = null
    private val voiceTimeout = Runnable {
        if (reading != null) {
            quiet()
            issue = getString(R.string.ai_no_voice)
        }
    }
    private val emphasis = Regex("""\*\*([^*\n]+)\*\*""")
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
        packDialog = savedInstanceState?.getBoolean("modelDialog") == true
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (android.os.Build.VERSION.SDK_INT >= 30) window.decorView.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        enableEdgeToEdge()
        setContent {
            val profile = remember { AssistantProfile.read(this) }
            JoviTheme(this,profile) { Screen(profile) }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        // Only the dialog visibility is needed here. Chat content stays in the ViewModel.
        outState.putBoolean("modelDialog", packDialog)
        super.onSaveInstanceState(outState)
    }
    override fun onResume() {
        super.onResume()
        resumed = WakeService.canUseText(this)
        if (!resumed) finish() else memory.resume()
    }
    private fun quiet() {
        mic?.close()
        mic = null
        listening = false
        preview = ""
        window.decorView.removeCallbacks(voiceTimeout)
        // An uninitialized engine can still hold its first request in a callback.
        if (reading != null) disposeSpeech() else speech?.stop()
        reading = null
    }
    private fun disposeSpeech() {
        speech?.destroy()
        speech = null
    }
    private fun readAloud(turn: AiExchange, vi: Boolean) {
        val stopping = reading === turn
        quiet()
        if (stopping || !resumed || !WakeService.canHearCommand(this)) return
        val text = AiPrompt.speechText(turn)
        if (text == null) {
            issue = if (vi) "Không đọc to lượt chat có thể chứa thông tin riêng tư."
                else "This turn may contain private information. Read aloud is unavailable."
            return
        }
        // Bind the installed TTS engine only after the user asks to read a safe turn.
        val engine = speech ?: SpokenFeedback(this).also { speech = it }
        issue = ""
        reading = turn
        window.decorView.postDelayed(voiceTimeout, 4_000L)
        engine.whenInitialized {
            if (reading !== turn || engine !== speech || !resumed) return@whenInitialized
            window.decorView.removeCallbacks(voiceTimeout)
            if (!WakeService.canHearCommand(this) || engine.availableVoices().isEmpty()) {
                reading = null
                issue = getString(R.string.ai_no_voice)
            } else engine.say(text) { if (reading === turn) reading = null }
        }
    }
    override fun onPause() {
        resumed = false
        memory.pause()
        quiet()
        super.onPause()
    }
    override fun onStop() {
        if (!isChangingConfigurations) {
            if (isFinishing) state.reset() else state.stop()
        }
        disposeSpeech()
        super.onStop()
    }
    override fun onDestroy() {
        memory.destroy()
        disposeSpeech()
        super.onDestroy()
    }
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> state.memoryCritical()
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> state.releaseModel()
        }
    }
    private fun dictate() {
        quiet()
        if (!resumed || state.busy || state.pack.working) return
        if (VoiceImportActivity.prompt(this, VoicePack.selected(this).tag)) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestMic.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        issue = ""
        if (!WakeService.canHearCommand(this)) {
            issue = getString(R.string.mic_interrupted)
            return
        }
        val session = VoiceInput(this, false)
        mic = session
        fun active() = resumed && mic === session
        session.dictate({ if (active()) listening = true }, { text ->
            if (active()) preview = text
        }, { phrase ->
            if (active()) {
                quiet()
                if (WakeService.canHearCommand(this)) state.edit((state.draft.trimEnd() + " " + phrase).trim())
                else issue = getString(R.string.mic_interrupted)
            }
        }, { error -> if (active()) { quiet(); issue = error } })
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun Screen(profile: AssistantProfile) {
        val s = state
        val vi = l("vi","en") == "vi"
        if (memory.visible) {
            ChatMemoryScreen(memory, vi)
            return
        }
        val colors = MaterialTheme.colorScheme
        val scroll = rememberLazyListState()
        val focus = LocalFocusManager.current
        val scope = rememberCoroutineScope()
        var confirm by rememberSaveable { mutableStateOf(false) }
        val pack = s.pack
        val supported = remember { LocalLanguageModel.deviceSupported() }
        val needPack = supported && !pack.active.bundled(BuildConfig.LITE) && !pack.installed
        fun openStorage() {
            quiet()
            issue = ""
            focus.clearFocus()
            pack.browse(pack.active)
            s.releaseModel()
            packDialog = true
        }
        fun openMemory() {
            quiet()
            issue = ""
            focus.clearFocus()
            memory.open()
        }
        val canClear = memory.reply != null || s.history.isNotEmpty() || s.busy || s.draft.isNotEmpty() || mic!=null
        fun send() {
            if (!s.canSend || mic!=null || !resumed || !WakeService.canUseText(this@AiChatActivity)) return
            quiet()
            issue = ""
            focus.clearFocus()
            if (memory.answer(s.draft.trim(), vi)) s.edit("") else s.send(vi)
        }
        val recalled = memory.reply
        LaunchedEffect(s.history.size, s.pending, scroll, recalled) {
            if (recalled != null) {
                scroll.scrollToItem(s.history.size)
            } else if (s.busy) {
                val last = s.history.size
                // Observe previews here and inside the active item only. Avoid invalidating
                // the entire screen or stealing the scroll position from a reader.
                snapshotFlow { s.partial }.collect { preview ->
                    if (preview.isEmpty() || (!scroll.isScrollInProgress &&
                            scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index == last)) {
                        scroll.scrollToItem(last, 10000)
                    }
                }
            } else if (s.history.isNotEmpty()) scroll.scrollToItem(s.history.lastIndex, 10000)
        }
        Surface(Modifier.fillMaxSize(),color=colors.background) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                val typing = WindowInsets.isImeVisible
                val pane = ChatPresentation.forPane(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale, typing)
                val messageHeight = maxHeight * .28f
                val idle = !s.busy && mic == null
                val showEdit = idle && s.draft.isEmpty() && recalled == null
                Column(Modifier.widthIn(max=680.dp).fillMaxSize().padding(horizontal=if (pane.compact) 10.dp else 16.dp)) {
                    if (pane.showHeader) Row(Modifier.fillMaxWidth().padding(vertical=if (pane.compact) 0.dp else 6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick={finish()}) { Icon(Icons.AutoMirrored.Filled.ArrowBack,l("Quay lại","Back")) }
                        Column(Modifier.weight(1f)) {
                            Text(l("Trò chuyện AI","AI chat"),modifier=Modifier.semantics { heading() },
                                style=if (pane.compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                            if (!typing || !pane.compact) Text(
                                if (!supported) l("Trả lời nhanh", "Quick answers") else if (needPack) l("Bản gọn","Lite")
                                    else if (pane.compact) "Qwen3 " + pack.active.label
                                    else (if (pack.automatic) l("Tự động · ", "Auto · ") else "") +
                                        l("Trên máy","On device")+" · Qwen3 "+pack.active.label,
                                color=colors.primary,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                        if (supported || pack.installed) IconButton(onClick={openStorage()}, enabled=idle) {
                            Icon(Icons.Default.Settings, l("Quản lý mô hình AI", "Manage AI model"))
                        }
                        val newChat = l("Chat mới","New chat")
                        val clear = { quiet(); focus.clearFocus(); confirm = true }
                        if (pane.compact) IconButton(onClick=clear,enabled=canClear) {
                            Icon(Icons.Default.Add,newChat)
                        } else TextButton(onClick=clear,enabled=canClear) {
                            Icon(Icons.Default.Add,null)
                            Text(newChat)
                        }
                    }
                    if (pane.showHeader && !typing) HorizontalDivider(color = colors.outlineVariant)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,
                        verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=if (pane.compact) 6.dp else 12.dp)) {
                        if (!s.busy && s.history.isEmpty() && recalled == null) item {
                            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                Text((memory.value?.name?.let { profile.copy(owner = it) } ?: profile).greeting(vi)+"!",
                                    style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,
                                    modifier=Modifier.semantics { heading() })
                                if (!supported) {
                                    Text(l("Bạn có thể hỏi giờ, ngày và tính nhanh. Trò chuyện tự do cần Android 64 bit ARM64 hoặc x86-64.",
                                        "Time, date and calculations work here. General chat requires 64-bit Android on ARM64 or x86-64."))
                                } else if (needPack) {
                                    Text(l("Bạn có thể hỏi kiến thức có nguồn, xem ngày giờ và tính toán. Nạp Qwen3 để trò chuyện tự do.",
                                        "Ask for a sourced fact, the date, the time or a calculation. Import Qwen3 for general chat."))
                                    Button(onClick={openStorage()}, enabled=idle, modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                                        Text(l("Nạp mô hình AI", "Import AI model"))
                                    }
                                } else Text(l("Bạn có thể hỏi tiếp về câu vừa trả lời. Chat AI không điều khiển điện thoại.",
                                    "Ask follow-up questions. AI chat cannot control your phone."))
                                val prompts = if (needPack || !supported) listOf(
                                    l("Thủ đô của Việt Nam là gì?", "What is the capital of Vietnam?"),
                                    l("Ai là tác giả Truyện Kiều?", "What does CPU stand for?"),
                                    l("15% của 80.000 đồng", "125 × 8")
                                ) else listOf(
                                    l("Thủ đô của Việt Nam là gì?","What is the capital of Vietnam?"),
                                    l("Gợi ý 3 cách học tiếng Anh mỗi ngày.","Suggest three ways to practice English every day."),
                                    l("Viết lời chúc sinh nhật ngắn cho bạn thân.","Write a short birthday wish for a close friend.")
                                )
                                for (prompt in prompts) {
                                    Surface(onClick={s.edit(prompt);issue=""},enabled=idle,
                                        shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                                        Row(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                                            Text(prompt,Modifier.weight(1f).padding(end=12.dp))
                                            Icon(Icons.AutoMirrored.Filled.ArrowForward,null,tint=colors.primary,modifier=Modifier.size(20.dp))
                                        }
                                    }
                                }
                                Text(l("Quay lại sẽ xóa phiên chat. Khi bật ngữ cảnh, AI có thể dùng 4 lượt gần nhất và tối đa 3 chủ đề cũ. Tắt để quên các lượt trước. Các lượt được nhận diện là nhạy cảm cũng không được dùng lại.",
                                    "Back clears this chat. Context includes up to 4 recent turns and 3 older topics. Turn it off to forget earlier turns. Turns flagged as sensitive are also excluded.") +
                                    if (supported && !pack.installed) l(" Gói đang chọn cần khoảng "+pack.active.setupMb+" MB trống.", " The selected model needs about "+pack.active.setupMb+" MB free.") else "",
                                    color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                            }
                        }
                        itemsIndexed(s.history) { index, pair ->
                            Exchange(pair.question, pair.answer, pair.capped, false, profile, reading === pair,
                                edit = if (showEdit && index == s.history.lastIndex) {
                                    { quiet(); issue = ""; s.edit(pair.question) }
                                } else null) {
                                readAloud(pair, vi)
                            }
                        }
                        if (recalled != null) item {
                            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                                color = colors.surfaceVariant) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(l("Ghi nhớ · Trên máy", "Memory · On device"), fontWeight = FontWeight.Bold)
                                    if (recalled.question.isNotEmpty()) Text(recalled.question)
                                    Text(recalled.answer)
                                    TextButton(onClick = { memory.dismiss() }) { Text(l("Ẩn", "Hide")) }
                                }
                            }
                        }
                        if (s.busy) item {
                            Exchange(s.pending, s.partial, false, true, profile, false) {}
                        }
                        // In a short pane the tools can scroll away, leaving the composer reachable.
                        if (idle && !pane.showHeader && (issue.isNotBlank() || s.error != null)) {
                            item { ChatNotice(needPack, Dp.Infinity, ::openStorage) }
                        }
                        if (idle && !pane.pinOptions) item { ChatOptions(pane.compact, ::openMemory) }
                        if (idle && !pane.showDisclaimer && !typing) item { Disclaimer() }
                    }
                    if (idle && pane.pinOptions) ChatOptions(pane.compact, ::openMemory)
                    if (idle) {
                        if (pane.showHeader) ChatNotice(needPack, messageHeight, ::openStorage)
                        ChatComposer(pane, ::send)
                    } else ActiveTurn(pane)
                    if (pane.showDisclaimer) Disclaimer()
                }
            }
        }
        if (packDialog || pack.working) {
            PackDialog(pack,
                dismiss = {
                    packDialog = false
                    if (s.error == AiIssue.MISSING && (pack.installed || pack.active.bundled(BuildConfig.LITE))) s.edit(s.draft)
                },
                pick = { document.launch(arrayOf("*/*")) }
            )
        }
        if (confirm) AlertDialog(onDismissRequest={confirm=false},
            title={Text(l("Bắt đầu chat mới?","Start a new chat?"))},
            text={Text(l("Xóa cuộc trò chuyện và bản nháp hiện tại. Ghi nhớ đã lưu vẫn được giữ.",
                "The current chat and draft will be cleared. Saved memories are kept."))},
            confirmButton={TextButton(onClick={memory.dismiss();s.reset();issue="";confirm=false;scope.launch{scroll.scrollToItem(0)}}) {
                Text(l("Xóa và bắt đầu","Clear and start"))
            }},
            dismissButton={TextButton(onClick={confirm=false}){Text(l("Hủy","Cancel"))}})
    }

    @Composable private fun ChatNotice(needPack: Boolean, messageHeight: Dp, openStorage: () -> Unit) {
        val s = state
        val pack = s.pack
        val colors = MaterialTheme.colorScheme
        val warning = when(s.error) {
            AiIssue.MISSING -> l("Cần nạp mô hình Qwen3 để trả lời câu này.", "Import Qwen3 to answer this question.")
            AiIssue.SPACE -> l("Hãy để trống "+pack.active.setupMb+" MB rồi thử lại.","Keep "+pack.active.setupMb+" MB free and retry.")
            AiIssue.MEMORY -> l("Máy đang thiếu RAM để chạy AI. Đóng bớt ứng dụng rồi thử lại.","Low memory. Close other apps and try again.")
            AiIssue.THERMAL -> l("Máy đang quá nóng. Câu hỏi vẫn còn, hãy thử lại khi máy nguội.",
                "Device too hot. Your question is kept. Retry after cooling down.")
            AiIssue.DEVICE -> l("Cần Android 64 bit hỗ trợ ARM64 hoặc x86-64.","Requires 64-bit Android on ARM64 or x86-64.")
            AiIssue.SHORTEN -> l("Câu hỏi quá dài với mô hình này. Hãy rút ngắn.","Too many tokens. Shorten your question.")
            AiIssue.EMPTY -> l("Chưa có câu trả lời. Bạn thử diễn đạt lại câu hỏi nhé.","No answer was generated. Try rephrasing your question.")
            AiIssue.ENGINE -> l("Không chạy được mô hình. Đóng bớt ứng dụng rồi thử lại.","Could not run the model. Close other apps and retry.")
            AiIssue.STOPPED -> l("Đã dừng. Bạn có thể sửa và gửi lại.","Stopped. Edit and send again.")
            AiIssue.TIMEOUT -> l("Hết thời gian. Hãy thử câu ngắn hơn.","Timed out. Try a shorter question.")
            null -> ""
        }
        val message = issue.ifBlank { warning }
        if (message.isNotBlank()) {
            val notice = message == getString(R.string.ai_mic_ready) ||
                (issue.isBlank() && s.error == AiIssue.STOPPED)
            Surface(Modifier.fillMaxWidth(),color=if (notice) colors.primaryContainer else colors.errorContainer,
                contentColor=if (notice) colors.onSurface else colors.onErrorContainer,shape=MaterialTheme.shapes.medium) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    val scrollable = if (messageHeight == Dp.Infinity) Modifier else
                        Modifier.heightIn(max=messageHeight).verticalScroll(rememberScrollState())
                    Column(Modifier.weight(1f).then(scrollable).padding(start=12.dp,top=8.dp,bottom=8.dp)) {
                        Text(message,style=MaterialTheme.typography.bodyMedium,
                            modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                        if (needPack && s.error == AiIssue.MISSING && s.history.isNotEmpty()) {
                            TextButton(onClick={openStorage()}) { Text(l("Nạp mô hình AI", "Import AI model")) }
                        }
                    }
                    IconButton(onClick={if (issue.isNotBlank()) issue="" else s.edit(s.draft)}) {
                        Icon(Icons.Default.Close,l("Ẩn thông báo","Dismiss notice"))
                    }
                }
            }
        }
    }

    @Composable private fun ActiveTurn(pane: ChatPresentation) {
        val s = state
        val colors = MaterialTheme.colorScheme
        if (mic != null && preview.isNotBlank()) {
            Text(preview, maxLines = if (pane.compact) 2 else 3, color = colors.onSurfaceVariant,
                overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if (s.busy) ElapsedTime()
            FilledTonalButton(onClick={quiet();if(s.busy)s.stop()},
                colors=ButtonDefaults.filledTonalButtonColors(containerColor=colors.primaryContainer,
                    contentColor=colors.onPrimaryContainer),
                modifier=Modifier.weight(1f).heightIn(min=48.dp)) {
                Text(when {
                    s.busy -> l("Dừng trả lời","Stop generating")
                    !listening -> l("Đang mở mic · Hủy", "Starting mic · Cancel")
                    preview == getString(R.string.voice_processing) -> l("Hủy nhập", "Cancel dictation")
                    else -> l("Đang nghe · Hủy", "Listening · Cancel")
                })
            }
        }
    }

    @Composable private fun ChatComposer(pane: ChatPresentation, send: () -> Unit) {
        val s = state
        val colors = MaterialTheme.colorScheme
        val focus = LocalFocusManager.current
        val tooLong=s.draft.length>AiPrompt.MAX_CHARS
        if (s.draft.length >= AiPrompt.MAX_CHARS - 80) {
            Text(if (tooLong) l("Tối đa 800 ký tự","Limit of 800 characters")
                else s.draft.length.toString() + " / " + AiPrompt.MAX_CHARS,
                style=MaterialTheme.typography.bodySmall,color=if (tooLong) colors.error else colors.onSurfaceVariant,
                modifier=Modifier.padding(top=4.dp))
        }
        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(vertical=5.dp)){
            OutlinedTextField(value=s.draft,onValueChange={s.edit(it);issue=""},
                modifier=Modifier.weight(1f).sendOnEnter(send),
                shape=RoundedCornerShape(22.dp),maxLines=pane.draftLines,isError=tooLong,
                colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=colors.surface,focusedContainerColor=colors.surface),
                placeholder={ Text(l("Hỏi AI","Ask AI"),maxLines=1,overflow=TextOverflow.Ellipsis) },
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send,autoCorrectEnabled=false),
                keyboardActions=KeyboardActions(onSend={send()}),
                trailingIcon={ IconButton(onClick={focus.clearFocus();dictate()}) {
                    Icon(painterResource(R.drawable.ic_ai_mic),l("Nhập bằng giọng nói","Dictate"),tint=colors.primary)
                } })
            Spacer(Modifier.width(6.dp))
            FilledIconButton(onClick=send,enabled=s.canSend,modifier=Modifier.size(48.dp)){
                Icon(Icons.AutoMirrored.Filled.Send,l("Gửi","Send"))
            }
        }
    }

    @Composable private fun Disclaimer() {
        Text(l("AI có thể trả lời sai. Hãy kiểm tra thông tin quan trọng.","AI can make mistakes. Verify important facts."),
            color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,
            modifier=Modifier.padding(bottom=6.dp))
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun ChatOptions(compact: Boolean, openMemory: () -> Unit) {
        val s = state
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val label = when {
                !s.useContext -> l("Ngữ cảnh tắt", "Context off")
                compact -> l("Ngữ cảnh bật", "Context on")
                else -> l("Ngữ cảnh · 4 lượt + chủ đề", "Context · 4 turns + topics")
            }
            FilterChip(selected=s.useContext, onClick={quiet();s.changeContext(!s.useContext)},
                colors=FilterChipDefaults.filterChipColors(selectedContainerColor=MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor=MaterialTheme.colorScheme.onPrimaryContainer), label={Text(label)})
            TextButton(onClick=openMemory, enabled=!s.pack.working) { Text(l("Ghi nhớ", "Memory")) }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun Exchange(question: String, answer: String, capped: Boolean, generating: Boolean,
                                     profile: AssistantProfile, isReading: Boolean, edit: (() -> Unit)? = null, read: () -> Unit) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Surface(Modifier.align(Alignment.End).padding(start=22.dp),shape=RoundedCornerShape(18.dp,18.dp,4.dp,18.dp),
                color=colors.primaryContainer,contentColor=colors.onSurface) {
                Text(question,Modifier.padding(14.dp))
            }
            Surface(shape=RoundedCornerShape(4.dp,18.dp,18.dp,18.dp),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(profile.assistant + if (!generating && remember(answer) { OfflineKnowledge.isGrounded(answer) })
                        l(" · Kiến thức ngoại tuyến"," · Offline reference") else " · AI",
                        color=colors.primary,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleSmall)
                    if (generating && answer.isBlank()) {
                        Text(l("Đang chuẩn bị câu trả lời…","Preparing a response…"),
                            modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                        if (voiceMotionAllowed(profile.reduceMotion)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    } else if (generating) {
                        Text(answer, lineHeight = 24.sp)
                    } else SelectionContainer {
                        val rich = remember(answer) {
                            buildAnnotatedString {
                                var cursor = 0
                                for (match in emphasis.findAll(answer)) {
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
                    if (!generating) FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick=read,enabled=!state.busy && mic==null) {
                            Icon(if (isReading) Icons.Default.Close else Icons.Default.PlayArrow,null,Modifier.size(18.dp))
                            Text(if(isReading)l("Dừng đọc","Stop reading") else l("Đọc lại","Read aloud"),Modifier.padding(start=4.dp))
                        }
                        if (edit != null) TextButton(onClick=edit) {
                            Icon(Icons.Default.Edit,null,Modifier.size(18.dp))
                            Text(l("Sửa câu hỏi","Edit question"),Modifier.padding(start=4.dp))
                        }
                    }
                }
            }
        }
    }
}

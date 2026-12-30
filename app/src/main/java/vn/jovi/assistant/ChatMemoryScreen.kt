package vn.jovi.assistant

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun MemoryKind.label(vi: Boolean) = when (this) {
    MemoryKind.NAME -> if (vi) "Tên gọi" else "Preferred name"
    MemoryKind.PREFERENCE -> if (vi) "Sở thích" else "Interest"
    MemoryKind.HABIT -> if (vi) "Thói quen" else "Habit"
    MemoryKind.FACT -> if (vi) "Thông tin" else "Fact"
}

@Composable
internal fun ChatMemoryScreen(session: ChatMemorySession, vi: Boolean) {
    fun l(v: String, e: String) = if (vi) v else e
    val memory = session.value
    // Keep drafts and deletion confirmations out of saved state. Negative indices denote bulk actions.
    var editor by remember(memory) { mutableStateOf<Int?>(null) }
    var deletion by remember(memory) { mutableStateOf<Int?>(null) }
    fun back() { if (editor != null) editor = null else session.close() }
    BackHandler { back() }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, l("Quay lại", "Back"))
                    }
                    Text(l("Ghi nhớ trong Chat AI", "AI chat memory"), style = MaterialTheme.typography.titleLarge)
                }
                key(editor) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when {
                            session.working -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            session.failed || memory == null -> {
                                Text(l("Không thể đọc hoặc cập nhật ghi nhớ đã mã hóa. Thử lại trước khi xóa.",
                                    "Could not read or update encrypted memories. Retry before erasing."))
                                Button(onClick = { session.reload() }) { Text(l("Thử lại", "Retry")) }
                                EraseButton(vi) { deletion = -1 }
                            }
                            editor != null -> CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                                MemoryEditor(memory, editor?.takeIf { it >= 0 }, vi,
                                    cancel = { editor = null },
                                    save = { next -> editor = null; session.change(memory, next) })
                            }
                            else -> {
                                Text(l("Chỉ lưu những mục bạn nhập và chọn Lưu. Chat AI dùng tên để chào bạn, hiển thị thông tin khi bạn hỏi và gợi ý theo thói quen, sở thích.",
                                    "Only items you enter and save are kept. Chat uses your name in greetings, recalls facts on request and suggests activities based on your habits and interests."))
                                Text(l("Ghi nhớ được mã hóa trên máy. Jovi không gửi các mục này lên mạng, chuyển cho mô hình hoặc đọc to. Chat mới và tắt ngữ cảnh vẫn giữ ghi nhớ.",
                                    "Memories are encrypted on this device. Jovi never sends them online, passes them to the model or reads them aloud. Starting a new chat or turning context off retains them."),
                                    style = MaterialTheme.typography.bodyMedium)
                                if (!memory.enabled) {
                                    Text(l("Ghi nhớ đang tắt", "Memory is off"), fontWeight = FontWeight.Bold)
                                    Button(onClick = { session.change(memory, ChatMemory(enabled = true)) }) {
                                        Text(l("Bật ghi nhớ", "Enable memory"))
                                    }
                                } else {
                                    Text(l("Đã lưu ${memory.total}/${ChatMemory.LIMIT} mục",
                                        "${memory.total}/${ChatMemory.LIMIT} items saved"), fontWeight = FontWeight.Bold)
                                    if (memory.hidden > 0) {
                                        Text(l("Có ${memory.hidden} mục cũ bị ẩn vì không còn đạt điều kiện riêng tư. Bạn vẫn có thể dùng và chỉnh sửa các mục khác.",
                                            "${memory.hidden} older items no longer meet the privacy rules and are hidden. You can still use and edit the other items."))
                                        TextButton(onClick = { deletion = -2 }) {
                                            Text(l("Xóa mục bị ẩn", "Remove hidden items"), color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                    if (memory.total < ChatMemory.LIMIT) {
                                        Button(onClick = { editor = -1 }) { Text(l("Thêm ghi nhớ", "Add memory")) }
                                    }
                                    memory.items.forEachIndexed { index, item ->
                                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                                            color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Column(Modifier.padding(14.dp)) {
                                                Text(item.kind.label(vi), fontWeight = FontWeight.SemiBold)
                                                Text(item.text)
                                                Row {
                                                    TextButton(onClick = { editor = index }) { Text(l("Sửa", "Edit")) }
                                                    TextButton(onClick = { deletion = index }) {
                                                        Text(l("Xóa", "Delete"), color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Text(l("Thử hỏi “Bạn nhớ gì về tôi?”, “Buổi sáng mình thường làm gì?” hoặc “Gợi ý theo thói quen và sở thích của mình”.",
                                        "Try “What do you remember about me?”, “What do I usually do in the morning?” or “Suggest activities based on my habits and interests”."))
                                    EraseButton(vi) { deletion = -1 }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deletion?.let { index ->
        val all = index == -1
        val hidden = index == -2
        AlertDialog(
            onDismissRequest = { deletion = null },
            title = { Text(if (all) l("Tắt và xóa mọi ghi nhớ?", "Turn off and erase all memories?")
                else if (hidden) l("Xóa các mục bị ẩn?", "Remove hidden items?")
                else l("Xóa mục đã chọn?", "Delete this item?")) },
            text = { Text(if (all) l("Mọi ghi nhớ trong Chat AI sẽ bị xóa vĩnh viễn. Hồ sơ, âm lượng và nhạc giữ nguyên.",
                "All AI chat memories will be permanently deleted. Your profile, volume and music settings will stay the same.")
                else if (hidden) l("Chỉ các mục bị ẩn sẽ bị xóa vĩnh viễn.", "Only hidden items will be permanently deleted.")
                else l("Bạn không thể hoàn tác.", "This cannot be undone.")) },
            confirmButton = {
                TextButton(onClick = {
                    deletion = null
                    when {
                        all -> session.erase()
                        memory == null -> Unit
                        hidden -> session.change(memory, memory.copy(hidden = 0))
                        else -> memory.delete(index)?.let { session.change(memory, it) }
                    }
                }) { Text(l("Xóa", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletion = null }) { Text(l("Hủy", "Cancel")) } }
        )
    }
}

@Composable
private fun EraseButton(vi: Boolean, erase: () -> Unit) {
    TextButton(onClick = erase) {
        Text(if (vi) "Tắt và xóa tất cả ghi nhớ" else "Turn off and erase all memories",
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun MemoryEditor(memory: ChatMemory, index: Int?, vi: Boolean, cancel: () -> Unit, save: (ChatMemory) -> Unit) {
    fun l(v: String, e: String) = if (vi) v else e
    val previous = index?.let { memory.items[it] }
    var kind by remember { mutableStateOf(previous?.kind ?: if (memory.name == null) MemoryKind.NAME else MemoryKind.PREFERENCE) }
    var text by remember { mutableStateOf(previous?.text.orEmpty()) }
    val next = remember(kind, text) { memory.save(index, kind, text) }
    Text(l("Loại ghi nhớ", "Memory type"), fontWeight = FontWeight.Bold)
    val types = MemoryKind.entries.filter { it != MemoryKind.NAME || previous?.kind == it || memory.name == null }
    types.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { type ->
                FilterChip(selected = type == kind, onClick = { kind = type }, label = { Text(type.label(vi)) })
            }
        }
    }
    if (kind == MemoryKind.HABIT) {
        Text(l("Ghi rõ buổi sáng, trưa, chiều hoặc tối để hỏi lại theo từng buổi. Ghi nhớ không tạo lịch nhắc.",
            "Include morning, noon, afternoon or evening to recall habits by time of day. Saving a habit does not set a reminder."))
    }
    Text(l("Dùng tên gọi hoặc thông tin chung. Tránh mật khẩu, số điện thoại, địa chỉ, dữ liệu y tế và tài chính. Bàn phím hệ thống có thể dùng mạng.",
        "Use a nickname or general information. Avoid passwords, phone numbers, addresses, health and financial data. Your keyboard may use the network."),
        style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = text, onValueChange = { if (it.length <= 120) text = it },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        label = { Text(kind.label(vi)) },
        placeholder = { Text(when (kind) {
            MemoryKind.NAME -> "An"
            MemoryKind.PREFERENCE -> l("Vẽ màu nước", "Watercolor painting")
            MemoryKind.HABIT -> l("Đi bộ mỗi sáng", "Walking every morning")
            MemoryKind.FACT -> l("Đang học tiếng Anh", "Learning English")
        }) },
        supportingText = { Text("${text.length}/${kind.limit}") },
        isError = text.isNotEmpty() && next == null
    )
    if (text.isNotEmpty() && next == null) {
        Text(l("Hãy rút ngắn nội dung, tránh thông tin riêng tư, ký tự đặc biệt và mục trùng lặp.",
            "Shorten the text or remove private information, special characters or duplicate items."),
            color = MaterialTheme.colorScheme.error)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { next?.let(save) }, enabled = next != null && next != memory) { Text(l("Lưu", "Save")) }
        TextButton(onClick = cancel) { Text(l("Hủy", "Cancel")) }
    }
}

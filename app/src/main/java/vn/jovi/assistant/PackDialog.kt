package vn.jovi.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun PackDialog(pack: AiPackState, dismiss: () -> Unit, pick: () -> Unit) {
    val choice = pack.target
    var confirm by rememberSaveable(choice.label) { mutableStateOf(false) }
    val removing = confirm && pack.available
    val busy = pack.working
    val supported = remember { LocalLanguageModel.deviceSupported() }
    val needsImport = supported && !choice.bundled(BuildConfig.LITE) && !pack.available
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(if (removing) l("Gỡ dữ liệu AI?", "Remove AI files?") else "Qwen3 · "+choice.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (supported && !removing && !busy) {
                    Text(l("Đang chọn", "Selected") + " · Qwen3 " + pack.active.label)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QwenProfile.entries.forEach { option ->
                            FilterChip(selected = option == choice, onClick = { pack.browse(option) },
                                label = { Text(option.label) })
                        }
                    }
                    if (choice != QwenProfile.SMALL) Text(l(
                        "Thử nghiệm. Cần nhiều RAM hơn và có thể trả lời chậm. Nếu máy thiếu bộ nhớ, chọn lại 0.6B.",
                        "Experimental. Uses more RAM and may run slowly. Switch back to 0.6B if memory is low."))
                }
                when {
                    busy && pack.removing -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    busy -> {
                        val percent = pack.percent ?: 0
                        Text(l("Đang nạp và kiểm tra", "Importing and verifying") + " · $percent%")
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    removing -> Text(l("Gỡ bản sao riêng của Jovi. Tệp gốc vẫn còn. Nếu đang dùng gói này, ứng dụng sẽ chuyển về 0.6B.",
                        "Remove Jovi’s private files and keep the original. Removing the active model switches back to 0.6B."))
                    pack.available -> Text(l("Đã có bản sao trên máy.", "A private copy is on this device."))
                    !supported -> Text(l("Trò chuyện tự do cần Android 64 bit ARM64 hoặc x86-64.",
                        "General chat requires 64-bit Android on ARM64 or x86-64."))
                    needsImport -> Text(l("Chọn tệp "+choice.fileName+" trên máy. Cần khoảng "+choice.setupMb+
                        " MB trống. Jovi sẽ kiểm tra tệp rồi dùng gói này nếu hợp lệ.",
                        "Choose "+choice.fileName+" on this device. Keep about "+choice.setupMb+
                        " MB free. Jovi will verify and activate the model."))
                    else -> Text(l("Mô hình có sẵn trong ứng dụng. Lần đầu trò chuyện cần khoảng 560 MB trống để chuẩn bị.",
                        "The model is bundled. First use needs about 560 MB free for setup."))
                }
                if (!busy && !removing && pack.available)
                    TextButton(onClick = { confirm = true }) { Text(l("Giải phóng dung lượng", "Free space")) }
                if (!busy) pack.issue?.let {
                    Text(when (it) {
                        PackIssue.WRONG_FILE -> l("Sai tệp hoặc tệp chưa tải xong. Hãy chọn đúng bản Qwen3 của Jovi.", "Unexpected or incomplete file. Choose the Jovi Qwen3 model.")
                        PackIssue.SPACE -> l("Cần khoảng "+choice.setupMb+" MB trống.", "Keep about "+choice.setupMb+" MB free.")
                        PackIssue.ACCESS -> l("Không đọc được tệp. Hãy thử bản lưu trên máy.", "File unavailable. Try a local copy.")
                        PackIssue.REMOVAL -> l("Chưa gỡ hết dữ liệu. Hãy thử lại.", "Removal incomplete. Try again.")
                    }, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when {
                busy -> if (!pack.removing) TextButton(onClick = pack::cancel) { Text(l("Dừng nạp", "Stop import")) }
                needsImport -> Button(onClick = pick) { Text(l("Chọn tệp", "Choose file")) }
                removing -> TextButton(onClick = { confirm = false; pack.change(null) }) { Text(l("Gỡ dữ liệu AI", "Remove files")) }
                supported && choice != pack.active -> Button(onClick = { pack.select(); dismiss() }) {
                    Text(l("Sử dụng", "Use model"))
                }
                else -> TextButton(onClick = dismiss) { Text(l("Đã hiểu", "Got it")) }
            }
        },
        dismissButton = {
            if (!busy && (needsImport || removing || choice != pack.active)) TextButton(onClick = { if (removing) confirm = false else dismiss() }) {
                Text(if (removing) l("Hủy", "Cancel") else l("Đóng", "Close"))
            }
        }
    )
}

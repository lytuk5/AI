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
    var confirm by rememberSaveable { mutableStateOf(false) }
    val removing = confirm && pack.installed
    val busy = pack.working
    val needsImport = BuildConfig.LITE && !pack.installed
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(if (removing) l("Gỡ dữ liệu AI?", "Remove AI files?") else "Qwen3 · 0.6B") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    busy && pack.installed -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    busy -> {
                        val percent = pack.percent ?: 0
                        Text(l("Đang nạp và kiểm tra", "Importing and verifying") + " · $percent%")
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    removing -> Text(if (BuildConfig.LITE)
                        l("Bản gọn cần nạp lại tệp .onnx để trò chuyện tự do. Tệp gốc bạn chọn vẫn còn.",
                          "Lite needs the .onnx file again to chat. Your original file is kept.")
                        else l("Dữ liệu sẽ được khôi phục từ ứng dụng khi bạn hỏi AI lần tới.",
                            "AI files will be restored from the app the next time you ask AI."))
                    pack.installed -> Text(l("Mô hình đã có trên máy. Gỡ dữ liệu đã chuẩn bị để giải phóng khoảng 525 MB.",
                        "The model is on this device. Remove prepared files to free about 525 MB."))
                    needsImport -> Text(l("Chọn tệp Jovi-Qwen3-0.6B.onnx (525 MB) ở bộ nhớ máy. Jovi kiểm tra tệp rồi lưu bản sao riêng. Cần khoảng 560 MB trống.",
                        "Choose the local Jovi-Qwen3-0.6B.onnx file (525 MB). Jovi verifies and stores a private copy. Keep about 560 MB free."))
                    else -> Text(l("Mô hình có sẵn trong ứng dụng. Lần đầu trò chuyện cần khoảng 560 MB trống để chuẩn bị.",
                        "The model is bundled. First use needs about 560 MB free for setup."))
                }
                if (!busy) pack.issue?.let {
                    Text(when (it) {
                        PackIssue.WRONG_FILE -> l("Sai tệp hoặc tệp chưa tải xong. Hãy chọn đúng bản Qwen3 của Jovi.", "Unexpected or incomplete file. Choose the Jovi Qwen3 model.")
                        PackIssue.SPACE -> l("Cần thêm dung lượng. Hãy để trống 560 MB.", "Keep 560 MB free to import the model.")
                        PackIssue.ACCESS -> l("Không đọc được tệp. Hãy thử bản lưu trên máy.", "File unavailable. Try a local copy.")
                        PackIssue.REMOVAL -> l("Chưa gỡ hết dữ liệu. Hãy thử lại.", "Removal incomplete. Try again.")
                    }, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when {
                busy -> if (!pack.installed) TextButton(onClick = pack::cancel) { Text(l("Dừng nạp", "Stop import")) }
                needsImport -> Button(onClick = pick) { Text(l("Chọn tệp", "Choose file")) }
                removing -> TextButton(onClick = { confirm = false; pack.change(null) }) { Text(l("Gỡ dữ liệu AI", "Remove files")) }
                pack.installed -> TextButton(onClick = { confirm = true }) { Text(l("Giải phóng dung lượng", "Free space")) }
                else -> TextButton(onClick = dismiss) { Text(l("Đã hiểu", "Got it")) }
            }
        },
        dismissButton = {
            if (!busy && (needsImport || pack.installed)) TextButton(onClick = { if (removing) confirm = false else dismiss() }) {
                Text(if (removing) l("Hủy", "Cancel") else l("Đóng", "Close"))
            }
        }
    )
}

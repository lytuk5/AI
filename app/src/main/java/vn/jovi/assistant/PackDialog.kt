package vn.jovi.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackDialog(pack: AiPackState, dismiss: () -> Unit, pick: () -> Unit) {
    val choice = pack.target
    var confirm by rememberSaveable(choice.label) { mutableStateOf(false) }
    val removing = confirm && pack.canRemove
    val busy = pack.working
    val supported = remember { LocalLanguageModel.deviceSupported() }
    val needsImport = supported && !choice.bundled(BuildConfig.LITE) && !pack.available
    val canPin = supported && !needsImport && (pack.automatic || choice != pack.active)
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    var cancelling by rememberSaveable(busy, choice.label) { mutableStateOf(false) }
    LaunchedEffect(busy, removing, pack.issue, choice) { scroll.scrollTo(0) }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        containerColor = colors.surface,
        title = {
            Text(if (removing) l("Gỡ dữ liệu AI?", "Remove AI files?") else "Qwen3 · "+choice.label,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() })
        },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!busy && !removing) pack.issue?.let {
                    Text(when (it) {
                        PackIssue.WRONG_FILE -> l("Sai tệp hoặc tệp chưa tải xong. Hãy chọn đúng bản Qwen3 của Jovi.", "Unexpected or incomplete file. Choose the Jovi Qwen3 model.")
                        PackIssue.SPACE -> l("Cần khoảng "+choice.setupMb+" MB trống.", "Keep about "+choice.setupMb+" MB free.")
                        PackIssue.ACCESS -> l("Không đọc được tệp. Hãy thử bản lưu trên máy.", "File unavailable. Try a local copy.")
                        PackIssue.REMOVAL -> l("Chưa gỡ hết dữ liệu. Hãy thử lại.", "Removal incomplete. Try again.")
                    }, color = colors.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (!busy && !removing && pack.needsRepair) {
                    Text(l("Bản sao trên máy không hợp lệ. Hãy gỡ hoặc chọn lại tệp.",
                        "The local copy failed verification. Remove it or import the file again."), color = colors.error)
                }
                if (supported && !removing && !busy) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QwenProfile.entries.forEach { option ->
                            FilterChip(selected = option == choice, onClick = { pack.browse(option) },
                                label = { Text(option.label) })
                        }
                    }
                    if (!pack.canLoadTarget) Text(l("RAM hoặc nhiệt độ hiện tại chưa cho phép nạp gói này.",
                        "Current memory or temperature prevents loading this model."), color = MaterialTheme.colorScheme.error)
                    else if (choice != QwenProfile.SMALL) Text(l(
                        "Gói thử nghiệm. Có thể trả lời chậm hơn.", "Experimental model. Replies may take longer."))
                }
                when {
                    busy && pack.removing -> {
                        Text(l("Đang gỡ dữ liệu AI…", "Removing AI files…"),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    busy -> {
                        val percent = pack.percent ?: 0
                        Text(if (cancelling) l("Đang dừng nạp…", "Stopping import…")
                            else l("Đang nạp và kiểm tra", "Importing and verifying") + " · $percent%")
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        ElapsedTime()
                    }
                    removing -> Text(l("Gỡ bản sao riêng của Jovi. Tệp gốc vẫn còn. Nếu gỡ gói đang dùng, Jovi sẽ tự chọn trong các gói còn lại.",
                        "Remove Jovi’s private copy and keep the original. Removing the active model enables automatic selection."))
                    pack.available -> Text(l("Đã có bản sao trên máy.", "A private copy is on this device."))
                    !supported -> Text(l("Trò chuyện tự do cần Android 64 bit ARM64 hoặc x86-64.",
                        "General chat requires 64-bit Android on ARM64 or x86-64."))
                    needsImport -> Text(l("Chọn tệp "+choice.fileName+" trên máy. Cần khoảng "+choice.setupMb+
                        " MB trống. Jovi sẽ kiểm tra tệp trước khi cài.",
                        "Choose "+choice.fileName+" on this device. Keep about "+choice.setupMb+
                        " MB free. Jovi checks the file before installation."))
                    else -> Text(l("Mô hình có sẵn trong ứng dụng. Lần đầu trò chuyện cần khoảng 560 MB trống để chuẩn bị.",
                        "The model is bundled. First use needs about 560 MB free for setup."))
                }
                if (supported && !removing && !busy) {
                    HorizontalDivider(color = colors.outlineVariant)
                    val suggested = pack.recommendation
                    if (pack.automatic) {
                        Text(l("Tự chọn theo RAM", "Automatic selection"), fontWeight = FontWeight.SemiBold)
                        Text(l("Chỉ dùng mô hình có sẵn. Khi máy nóng hoặc tiết kiệm pin, Jovi ưu tiên gói nhẹ hơn.",
                            "Uses available models only. Prefers a smaller one when the device is warm or saving power."))
                    } else {
                        Text(l("Đã chọn cố định", "Fixed model") + " · Qwen3 " + pack.active.label)
                        TextButton(onClick = { pack.selectAutomatic(); dismiss() }) {
                            Text(l("Tự chọn theo RAM", "Select automatically"))
                        }
                    }
                    if (suggested != null) Text(l("Đề xuất hiện tại", "Recommended now") + " · Qwen3 " + suggested.label,
                        color = colors.primary)
                    else if (pack.hasCandidate) Text(l(
                        "Chưa có gói phù hợp để tự nạp. Đóng bớt ứng dụng hoặc chờ máy nguội.",
                        "No model is ready for automatic loading. Close other apps or let the device cool down."))
                }
                if (!busy && !removing && pack.canRemove)
                    TextButton(onClick = { confirm = true }) { Text(l("Giải phóng dung lượng", "Free space")) }
            }
        },
        confirmButton = {
            when {
                busy -> if (!pack.removing) TextButton(enabled = !cancelling, onClick = {
                    cancelling = true
                    pack.cancel()
                }) { Text(l("Dừng nạp", "Stop import")) }
                removing -> TextButton(onClick = { confirm = false; pack.change(null) }) { Text(l("Gỡ dữ liệu AI", "Remove files")) }
                needsImport -> Button(onClick = pick) { Text(l("Chọn tệp", "Choose file")) }
                canPin -> Button(onClick = { pack.select(); dismiss() }) {
                    Text(if (pack.automatic) l("Dùng cố định", "Pin model") else l("Sử dụng", "Use model"))
                }
                else -> TextButton(onClick = dismiss) { Text(l("Đã hiểu", "Got it")) }
            }
        },
        dismissButton = {
            if (!busy && (needsImport || removing || canPin)) TextButton(onClick = { if (removing) confirm = false else dismiss() }) {
                Text(if (removing) l("Hủy", "Cancel") else l("Đóng", "Close"))
            }
        }
    )
}

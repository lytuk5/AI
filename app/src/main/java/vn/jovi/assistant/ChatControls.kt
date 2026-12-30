package vn.jovi.assistant

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// Keep the timer outside live regions. TalkBack can read it on demand without
// announcing a new value every second or interrupting a spoken answer.
@Composable
internal fun ElapsedTime() {
    val started = rememberSaveable { SystemClock.elapsedRealtime() }
    val elapsed by produceState(0L, started) {
        while (isActive) {
            value = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            delay(1_000L - value % 1_000L)
        }
    }
    val label = elapsedLabel(elapsed)
    val seconds = elapsed / 1_000L
    val description = l("Đã chờ $seconds giây", if (seconds == 1L) "Waited 1 second" else "Waited $seconds seconds")
    Text(label, modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
        fontFamily = FontFamily.Monospace, maxLines = 1)
}

/** Holding Enter must not submit a second command. Leave Shift+Enter to the editor. */
internal fun Modifier.sendOnEnter(send: () -> Unit) = onPreviewKeyEvent { event ->
    if ((event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed) {
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) send()
        true
    } else false
}

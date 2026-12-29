package vn.jovi.assistant

import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.core.view.isVisible
import kotlinx.coroutines.launch

/**
 * Link to the existing section headings without making another copy of any
 * permission control or bypassing the native settings lock.
 */
@Composable
internal fun SettingsJumpMenu(card: LinearLayout, scroll: ScrollState, narrow: Boolean) {
    val panel = remember(card) { card.children.filterIsInstance<LinearLayout>().firstOrNull() } ?: return
    val headings = remember(panel) {
        panel.children.filterIsInstance<LinearLayout>().mapNotNull { block ->
            block.children.filterIsInstance<TextView>().firstOrNull { it.isAccessibilityHeading }
        }.toList()
    }
    if (headings.isEmpty()) return
    var available by remember(panel) { mutableStateOf(panel.isVisible) }
    var expanded by remember(panel) { mutableStateOf(false) }
    DisposableEffect(card) {
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            available = panel.isVisible
            if (!available) expanded = false
        }
        card.addOnLayoutChangeListener(listener)
        onDispose { card.removeOnLayoutChangeListener(listener) }
    }
    if (!available) return
    val scope = rememberCoroutineScope()
    val title = l("Đến mục", "Jump to")
    Box {
        if (narrow) {
            IconButton(onClick = { expanded = panel.isShown }) { Icon(Icons.AutoMirrored.Filled.List, title) }
        } else {
            TextButton(onClick = { expanded = panel.isShown }) {
                Icon(Icons.AutoMirrored.Filled.List, null)
                Spacer(Modifier.width(6.dp))
                Text(title)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 420.dp)) {
            headings.forEach { heading ->
                DropdownMenuItem(text = { Text(heading.text.toString()) }, onClick = {
                    expanded = false
                    scope.launch {
                        if (!panel.isShown || !heading.isShown) return@launch
                        val block = heading.parent as? LinearLayout ?: return@launch
                        scroll.scrollTo(panel.top + block.top)
                        if (heading.isShown) heading.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
                    }
                })
            }
        }
    }
}

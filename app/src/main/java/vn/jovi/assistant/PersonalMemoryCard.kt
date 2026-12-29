package vn.jovi.assistant

import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import vn.jovi.assistant.PersonalMemory.Mode
import vn.jovi.assistant.PersonalMemory.Request

/** Profile controls. Preference changes have their own confirmations, independent of profile edits. */
@Composable
internal fun PersonalMemoryCard(a: MainActivity) {
    var state by remember(a) { mutableStateOf(PersonalMemory.read(a)) }
    DisposableEffect(a) {
        val preferences = PersonalMemory.preferences(a)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            state = PersonalMemory.read(a)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        state = PersonalMemory.read(a)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    // Invalidate old editors if the preference changes in a different surface.
    var pending by remember(state) { mutableStateOf<Request?>(null) }
    var editingVolume by remember(state) { mutableStateOf(false) }
    var choosingMusic by remember(state) { mutableStateOf(false) }
    val vi = PersonalMemory.vietnamese(a)
    val locale = LocalConfiguration.current.locales[0]
    val musicDate = PersonalMemory.savedDate(state.musicDay(), locale)
    val volumeDate = PersonalMemory.savedDate(state.volumeDay(), locale)
    val enabled = state.enabled()
    val level = state.percent()
    val genre = state.genre()
    val hasVolume = PersonalMemory.valid(level)
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme

    fun applyChoice(choice: Request) {
        if (!PersonalMemory.change(a, state, choice)) {
            Toast.makeText(a, R.string.command_cancelled, Toast.LENGTH_SHORT).show()
        }
        state = PersonalMemory.read(a)
        pending = null
        editingVolume = false
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = enabled, role = Role.Switch,
                    onValueChange = { pending = Request(if (it) Mode.ENABLE else Mode.DISABLE) }
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.pm_title), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(checked = enabled, onCheckedChange = null)
            }
            Text(stringResource(R.string.pm_hint), style = type.bodyMedium)
            if (!enabled && genre != null) {
                Text(stringResource(R.string.pm_old), style = type.bodyMedium)
                Text(stringResource(R.string.pm_genre, genre.label(vi)))
            }
            if (enabled) {
                HorizontalDivider()
                Text(stringResource(R.string.pm_music), fontWeight = FontWeight.SemiBold)
                Text(
                    if (genre == null) stringResource(R.string.pref_empty)
                    else stringResource(R.string.pm_genre, genre.label(vi)),
                    style = type.bodyMedium
                )
                if (musicDate.isNotEmpty()) Text(stringResource(R.string.pm_date, musicDate), style = type.bodySmall)
                Row {
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick = { choosingMusic = true }) {
                            Text(stringResource(R.string.pm_choose))
                        }
                        DropdownMenu(
                            expanded = choosingMusic, onDismissRequest = { choosingMusic = false },
                            modifier = Modifier.heightIn(max = 300.dp)
                        ) {
                            MusicMemory.Genre.values().forEach { item ->
                                DropdownMenuItem(text = { Text(item.label(vi)) }, onClick = {
                                    choosingMusic = false
                                    pending = Request.music(item)
                                })
                            }
                        }
                    }
                    if (genre != null) {
                        TextButton(onClick = { pending = Request(Mode.FORGET_MUSIC) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.pm_forget_music))
                        }
                    }
                }
                HorizontalDivider()
                Text(stringResource(R.string.pm_level), fontWeight = FontWeight.SemiBold)
                Text(
                    if (hasVolume) stringResource(R.string.pm_volume, level)
                    else stringResource(R.string.pm_no_volume),
                    style = type.bodyMedium
                )
                if (volumeDate.isNotEmpty()) Text(stringResource(R.string.pm_date, volumeDate), style = type.bodySmall)
                Row {
                    TextButton(onClick = { editingVolume = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.pm_edit_volume))
                    }
                    if (hasVolume) {
                        TextButton(onClick = { pending = Request(Mode.FORGET_VOLUME) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.pm_delete_volume))
                        }
                    }
                }
                Text(stringResource(R.string.pm_examples), style = type.bodySmall)
            }
            if (!state.empty()) {
                TextButton(onClick = { pending = Request(Mode.CLEAR) }) {
                    Text(stringResource(R.string.pm_clear), color = colors.error)
                }
            }
        }
    }
    if (editingVolume) {
        var digits by remember { mutableStateOf(if (hasVolume) level.toString() else "") }
        val percent = digits.toIntOrNull() ?: PersonalMemory.UNSET
        val valid = PersonalMemory.valid(percent)
        AlertDialog(
            onDismissRequest = { editingVolume = false },
            title = { Text(stringResource(R.string.pm_edit_volume)) },
            text = {
                OutlinedTextField(
                    value = digits,
                    onValueChange = { if (it.length <= 3 && it.all { ch -> ch in '0'..'9' }) digits = it },
                    label = { Text(stringResource(R.string.pm_level)) },
                    supportingText = { Text(stringResource(if (valid) R.string.pm_save_hint else R.string.pm_range)) },
                    isError = digits.isNotEmpty() && !valid, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = { applyChoice(Request.volume(percent)) }, enabled = valid) {
                    Text(stringResource(R.string.pm_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingVolume = false }) { Text(stringResource(R.string.pm_cancel)) }
            }
        )
    }
    pending?.let { choice ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.pm_title)) },
            text = { Text(PersonalMemory.prompt(a, choice)) },
            confirmButton = {
                TextButton(onClick = { applyChoice(choice) }) { Text(stringResource(R.string.pm_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.pm_cancel)) }
            }
        )
    }
}

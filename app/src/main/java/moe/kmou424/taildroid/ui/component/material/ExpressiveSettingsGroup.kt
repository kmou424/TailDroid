package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun ExpressiveSettingsGroup(section: SettingSection) {
    section.title?.let {
        Text(
            it.resolve(),
            Modifier.padding(bottom = 8.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
    SegmentedList(section.entries.size) { index ->
        when (val entry = section.entries[index]) {
            is SettingEntry.Link ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    onClick = entry.click,
                    enabled = entry.enabled,
                    supporting = entry.detail?.let { { Text(it.resolve()) } },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            entry.value?.let {
                                val style = MaterialTheme.typography.bodyMedium
                                Text(it.resolve(), style = if (entry.monospace) style.merge(TaildroidDesignTokens.Numerals) else style)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                        }
                    },
                ) { Text(entry.title.resolve()) }
            is SettingEntry.Toggle ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    modifier =
                        Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(entry.checked)
                        },
                    onClick = { entry.change(!entry.checked) },
                    enabled = entry.enabled,
                    supporting = entry.summary?.let { { Text(it.resolve()) } },
                    trailing = { ExpressiveSwitch(entry.checked, null, entry.enabled) },
                ) { Text(entry.title.resolve()) }
            is SettingEntry.Choice -> ExpressiveSettingChoice(index, section.entries.size, entry)
            is SettingEntry.Value ->
                ExpressiveRow(index, section.entries.size, supporting = { Text(entry.detail.resolve()) }) { Text(entry.title.resolve()) }
            is SettingEntry.Badge ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    onClick = entry.click,
                    supporting = entry.detail?.let { { Text(it.resolve()) } },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusTag(entry.status.resolve(), entry.tone)
                            if (entry.click != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                        }
                    },
                ) { Text(entry.title.resolve()) }
        }
    }
}

@Composable
private fun ExpressiveSettingChoice(
    index: Int,
    count: Int,
    entry: SettingEntry.Choice,
) {
    var expanded by remember(entry.enabled) { mutableStateOf(false) }
    val labels = entry.labels.map { it.resolve() }
    Box {
        ExpressiveRow(
            index,
            count,
            onClick = { expanded = true },
            enabled = entry.enabled,
            supporting = entry.summary?.let { { Text(it.resolve()) } },
            trailing = { ExpressiveChoiceValue(labels[entry.selected]) },
        ) { Text(entry.title.resolve()) }
        Box(Modifier.align(Alignment.BottomEnd)) {
            ExpressiveMenu(labels, entry.selected, entry.select, expanded, dismiss = { expanded = false }, enabled = entry.enabled)
        }
    }
}

@Composable
fun ExpressiveEditDialog(
    request: EditRequest,
    dismiss: () -> Unit,
) {
    var value by rememberSaveable(request.value) { mutableStateOf(request.value) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(request.title.resolve()) },
        text = {
            OutlinedTextField(
                value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth(),
                supportingText = request.hint?.let { { Text(it.resolve()) } },
                singleLine = true,
            )
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = {
                request.save(value.trim())
                dismiss()
            }) { Text(stringResource(R.string.save)) }
        },
    )
}

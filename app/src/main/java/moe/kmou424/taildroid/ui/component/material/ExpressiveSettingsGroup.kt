package moe.kmou424.taildroid.ui.component.material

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.resolve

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
                    supporting = entry.detail?.let { { Text(it.resolve()) } },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                ) { Text(entry.title.resolve()) }
            is SettingEntry.Toggle ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    trailing = { ExpressiveSwitch(entry.checked, entry.change, entry.enabled) },
                ) { Text(entry.title.resolve()) }
            is SettingEntry.Choice ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    trailing = { ExpressiveMenu(entry.labels.map { it.resolve() }, entry.selected, entry.select) },
                ) { Text(entry.title.resolve()) }
            is SettingEntry.Value ->
                ExpressiveRow(index, section.entries.size, supporting = { Text(entry.detail.resolve()) }) { Text(entry.title.resolve()) }
            is SettingEntry.Badge ->
                ExpressiveRow(
                    index,
                    section.entries.size,
                    supporting = entry.detail?.let { { Text(it.resolve()) } },
                    trailing = { StatusTag(entry.status.resolve(), entry.tone) },
                ) { Text(entry.title.resolve()) }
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

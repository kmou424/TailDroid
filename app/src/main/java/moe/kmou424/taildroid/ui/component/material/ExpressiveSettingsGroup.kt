package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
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
        Text(it.resolve(), Modifier.padding(start = 12.dp, bottom = 8.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium)
    }
    SegmentedList(section.entries.size) { index ->
        when (val entry = section.entries[index]) {
            is SettingEntry.Link -> ExpressiveLink(entry.title.resolve(), entry.detail?.resolve(), entry.click)
            is SettingEntry.Toggle -> ExpressiveSwitch(entry.title.resolve(), entry.checked, entry.change, entry.enabled)
            is SettingEntry.Choice -> ExpressiveMenu(entry.title.resolve(), entry.labels.map { it.resolve() }, entry.selected, entry.select)
            is SettingEntry.Value ->
                ListItem(
                    headlineContent = { Text(entry.title.resolve()) },
                    supportingContent = { Text(entry.detail.resolve()) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            is SettingEntry.Badge ->
                ListItem(
                    headlineContent = { Text(entry.title.resolve()) },
                    supportingContent = entry.detail?.let { { Text(it.resolve()) } },
                    trailingContent = { StatusTag(entry.status.resolve(), entry.tone) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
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

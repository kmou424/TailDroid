package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.resolve
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward

@Composable
fun MiuixSettingsGroup(section: SettingSection) {
    section.title?.let { SmallTitle(it.resolve()) }
    MiuixSettingGroup {
        for (entry in section.entries) {
            when (entry) {
                is SettingEntry.Link ->
                    MiuixLink(
                        entry.title.resolve(),
                        entry.detail?.resolve(),
                        enabled = entry.enabled,
                        value = entry.value?.resolve(),
                        monospace = entry.monospace,
                        action = entry.click,
                    )
                is SettingEntry.Value -> BasicComponent(title = entry.title.resolve(), summary = entry.detail.resolve())
                is SettingEntry.Toggle ->
                    MiuixToggle(
                        entry.title.resolve(),
                        entry.checked,
                        entry.change,
                        entry.enabled,
                        entry.summary?.resolve(),
                    )
                is SettingEntry.Choice ->
                    MiuixChoice(
                        entry.title.resolve(),
                        entry.labels.map { it.resolve() },
                        entry.selected,
                        summary = entry.summary?.resolve(),
                        enabled = entry.enabled,
                        change = entry.select,
                    )
                is SettingEntry.Badge ->
                    BasicComponent(
                        title = entry.title.resolve(),
                        summary = entry.detail?.resolve(),
                        onClick = entry.click,
                        endActions = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                StatusTag(entry.status.resolve(), entry.tone)
                                if (entry.click != null) Icon(MiuixIcons.ChevronForward, null)
                            }
                        },
                    )
            }
        }
    }
}

@Composable
fun MiuixEditDialog(
    request: EditRequest,
    dismiss: () -> Unit,
) {
    val field = key(request.value) { rememberTextFieldState(request.value) }
    MiuixDialog(title = request.title.resolve(), dismiss = dismiss) {
        TextField(
            field,
            modifier = Modifier.fillMaxWidth(),
            label = request.hint?.resolve().orEmpty(),
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiuixDialogAction(stringResource(R.string.cancel), dismiss, Modifier.weight(1f))
            MiuixDialogAction(
                text = stringResource(R.string.save),
                action = {
                    request.save(field.text.toString().trim())
                    dismiss()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

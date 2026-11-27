package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixLink
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSheet
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun TaildropMiuix(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.taildrop),
        back = actions.dismiss.takeIf { state.shareOnly },
        overlay = {
            if (state.editingFolder) MiuixEditDialog(state.folderRequest(actions), actions.dismissFolder)
            if (state.choosing) {
                MiuixSheet(title = stringResource(R.string.pick_peer), dismiss = actions.dismiss) { padding ->
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), contentPadding = padding) {
                        if (state.targets.isEmpty()) item { Text(stringResource(R.string.no_online_peers)) }
                        items(state.targets) { peer -> MiuixLink(peer.name, peer.target) { actions.select(peer) } }
                    }
                }
            }
        },
    ) {
        if (state.shareOnly) {
            item { Text(stringResource(if (state.emptyShare) R.string.share_empty else R.string.pick_peer)) }
            if (!state.emptyShare) item { TextButton(stringResource(R.string.pick_peer), actions.pick) }
            return@MiuixPageScaffold
        }
        item {
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        actions.pick,
                        Modifier.fillMaxWidth(),
                        enabled = state.receiveEnabled,
                        minHeight = 48.dp,
                        cornerRadius = ButtonDefaults.CornerRadius,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(MiuixTaildroidIcons.UploadArrow, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.pick_files))
                        }
                    }
                    Button(
                        actions.receive,
                        Modifier.fillMaxWidth(),
                        enabled = state.receiveEnabled && !state.busy,
                        minHeight = 48.dp,
                        cornerRadius = ButtonDefaults.CornerRadius,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(MiuixTaildroidIcons.DownloadArrow, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.receive_waiting))
                        }
                    }
                }
            }
        }
        item {
            SmallTitle(stringResource(R.string.receive_settings))
            MiuixSettingGroup {
                SwitchPreference(
                    checked = state.autoReceive,
                    onCheckedChange = actions.setAutoReceive,
                    title = stringResource(R.string.auto_receive),
                    summary = stringResource(R.string.auto_receive_hint),
                    startAction = { Icon(MiuixIcons.Refresh, null) },
                    enabled = state.autoReceiveSupported && !state.busy,
                )
                ArrowPreference(
                    stringResource(R.string.receive_folder),
                    summary = state.folder,
                    onClick = actions.editFolder,
                    startAction = { Icon(MiuixIcons.Folder, null) },
                    enabled = state.settingsEnabled && !state.busy,
                )
            }
        }
        item { SmallTitle(stringResource(R.string.received_files)) }
        if (state.files.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) { Text(stringResource(R.string.no_received_files)) }
            }
        }
        if (state.files.isNotEmpty()) {
            item {
                MiuixSettingGroup {
                    state.files.forEach { file ->
                        BasicComponent(
                            title = file.name,
                            summary = file.displayMetadata(),
                            startAction = { Icon(MiuixIcons.File, null) },
                            bottomAction = {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(stringResource(R.string.open), { actions.open(file, false) })
                                    TextButton(stringResource(R.string.share), { actions.open(file, true) })
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

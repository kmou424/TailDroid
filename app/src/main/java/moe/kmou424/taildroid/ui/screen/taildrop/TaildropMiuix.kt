package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixActionMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixLink
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSheet
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun TaildropMiuix(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.taildrop),
        back = actions.dismiss.takeIf { state.shareOnly },
        actions = {
            if (!state.shareOnly) {
                MiuixPageIconButton(
                    MiuixTaildroidIcons.DownloadArrow,
                    stringResource(R.string.receive_waiting),
                    actions.receive,
                    state.receiveEnabled && !state.busy,
                )
            }
        },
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
            val palette = TaildroidDesignTokens.hero(HeroKind.Offline, resolvedColorMode(), UiMode.Miuix)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(palette.start, palette.end)), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                Text(
                    stringResource(state.sendHint),
                    Modifier.fillMaxWidth(),
                    color = palette.summary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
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
                    startAction = { Icon(MiuixTaildroidIcons.Refresh, null) },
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
        item {
            SmallTitle(stringResource(R.string.received_files))
            if (state.files.isEmpty()) {
                MiuixEmptyState(MiuixTaildroidIcons.File, R.string.no_received_files, R.string.empty_received_hint)
            } else {
                MiuixSettingGroup {
                    state.files.forEachIndexed { index, file ->
                        key(file.path) {
                            if (index != 0) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                            ReceivedFileMiuix(file, actions.open)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceivedFileMiuix(
    file: ReceivedFile,
    action: (ReceivedFile, Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val open = { action(file, false) }
    val share = { action(file, true) }
    val openLabel = stringResource(R.string.open)
    val shareLabel = stringResource(R.string.share)
    val colors = MiuixTheme.colorScheme
    val metadata = file.displayMetadata()
    Box {
        BasicComponent(
            title = file.name,
            summary = "${metadata.size}  ${metadata.timestamp}",
            modifier =
                Modifier.combinedClickable(
                    onClickLabel = openLabel,
                    onClick = open,
                    onLongClickLabel =
                        stringResource(
                            R.string.file_actions,
                        ),
                    onLongClick = {
                        expanded =
                            true
                    },
                ),
            startAction = { Icon(MiuixTaildroidIcons.File, null) },
            endActions = {
                IconButton(
                    onClick = share,
                    backgroundColor = colors.onSurface.copy(alpha = 0.07f),
                    cornerRadius = 24.dp,
                    minHeight = 48.dp,
                    minWidth = 48.dp,
                ) { Icon(MiuixTaildroidIcons.Share, shareLabel, Modifier.size(20.dp), tint = colors.onSurfaceVariantSummary) }
            },
        )
        MiuixActionMenu(
            expanded,
            { expanded = false },
            listOf(
                PageAction(openLabel, MiuixTaildroidIcons.File, run = open),
                PageAction(shareLabel, MiuixTaildroidIcons.Share, run = share),
            ),
        )
    }
}

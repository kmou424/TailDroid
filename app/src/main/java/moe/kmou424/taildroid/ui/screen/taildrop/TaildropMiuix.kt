package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixLink
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSheet
import moe.kmou424.taildroid.ui.component.miuix.MiuixToggle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun TaildropMiuix(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.taildrop),
        back = actions.dismiss.takeIf { state.shareOnly },
        overlay = {
            if (state.choosing) {
                MiuixSheet(title = stringResource(R.string.pick_peer), dismiss = actions.dismiss) {
                    if (state.targets.isEmpty()) Text(stringResource(R.string.no_online_peers))
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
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
            SmallTitle(stringResource(R.string.receive))
            Card(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.receive_folder))
                Text(state.folder)
                MiuixToggle(
                    stringResource(R.string.receive_foreground),
                    state.foreground,
                    actions.foreground,
                    enabled = state.receiveEnabled,
                )
                TextButton(
                    stringResource(R.string.receive_waiting),
                    actions.receive,
                    enabled = state.receiveEnabled && !state.busy,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
        item {
            SmallTitle(stringResource(R.string.send))
            Card(Modifier.fillMaxWidth()) { TextButton(stringResource(R.string.pick_files), actions.pick, enabled = state.receiveEnabled) }
        }
        item { SmallTitle(stringResource(R.string.received_files)) }
        if (state.files.isEmpty()) item { Text(stringResource(R.string.no_received_files)) }
        items(state.files, key = { it.path }) { file ->
            Card(Modifier.fillMaxWidth()) {
                Text(file.name)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(stringResource(R.string.open), { actions.open(file, false) })
                    TextButton(stringResource(R.string.share), { actions.open(file, true) })
                }
            }
        }
    }
}

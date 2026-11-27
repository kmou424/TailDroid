package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveEditDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun RuntimeMaterial(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.runtime),
        back = actions.back,
        overlay = { if (state.editing) ExpressiveEditDialog(state.folderRequest(actions), actions.dismissEdit) },
    ) {
        item {
            TonalCard(hero = true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Memory, null)
                    Text(state.version ?: stringResource(R.string.daemon), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    StatusTagMaterial(stringResource(state.daemonLabel), state.daemonTone)
                }
                state.pid?.let { Text(stringResource(R.string.daemon_pid, it), style = TaildroidDesignTokens.Numerals) }
                Text(stringResource(if (state.socket) R.string.socket_ready else R.string.socket_unavailable))
                FilledTonalButton(
                    actions.restart,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    state.available && !state.runtime.busy,
                    CircleShape,
                ) {
                    Text(stringResource(R.string.restart_daemon))
                }
            }
        }
        item { ExpressiveSettingsGroup(state.session()) }
        item { ExpressiveSettingsGroup(state.behavior(actions)) }
        item { ExpressiveSettingsGroup(state.environment(actions)) }
        if (state.expanded) {
            item {
                FilledTonalButton(
                    actions.check,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    state.available && !state.runtime.busy,
                    CircleShape,
                ) {
                    Text(stringResource(R.string.recheck))
                }
            }
        }
    }
}

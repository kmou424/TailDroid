package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Tasks
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun RuntimeMiuix(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.runtime),
        back = actions.back,
        overlay = { if (state.editing) MiuixEditDialog(state.folderRequest(actions), actions.dismissEdit) },
    ) {
        item {
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(18.dp), cornerRadius = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(MiuixIcons.Tasks, null)
                        Text(state.version ?: stringResource(R.string.daemon), Modifier.weight(1f), style = MiuixTheme.textStyles.title3)
                        StatusTagMiuix(stringResource(state.daemonLabel), state.daemonTone)
                    }
                    state.pid?.let { Text(stringResource(R.string.daemon_pid, it), style = TaildroidDesignTokens.Numerals) }
                    Text(stringResource(if (state.socket) R.string.socket_ready else R.string.socket_unavailable))
                    Button(
                        actions.restart,
                        Modifier.fillMaxWidth(),
                        enabled = state.available && !state.runtime.busy,
                        cornerRadius = ButtonDefaults.CornerRadius,
                        minHeight = 48.dp,
                    ) { Text(stringResource(R.string.restart_daemon)) }
                }
            }
        }
        item { MiuixSettingsGroup(state.session()) }
        item { MiuixSettingsGroup(state.behavior(actions)) }
        item { MiuixSettingsGroup(state.environment(actions)) }
        if (state.expanded) {
            item {
                Button(actions.check, Modifier.fillMaxWidth(), enabled = state.available && !state.runtime.busy, minHeight = 48.dp) {
                    Text(stringResource(R.string.recheck))
                }
            }
        }
    }
}

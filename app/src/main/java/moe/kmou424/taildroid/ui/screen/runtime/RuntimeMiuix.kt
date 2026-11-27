package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.theme.StatusTone
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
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
            val colors = MiuixTheme.colorScheme
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(18.dp), cornerRadius = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(MiuixTaildroidIcons.Chip, null, Modifier.size(26.dp), tint = colors.onSurfaceContainer)
                        Text(stringResource(R.string.daemon), Modifier.weight(1f), style = MiuixTheme.textStyles.title3)
                        StatusTagMiuix(stringResource(state.daemonLabel), state.daemonTone)
                    }
                    val socket = stringResource(if (state.socket) R.string.socket_ready else R.string.socket_unavailable)
                    val subtitle = listOfNotNull(state.version, state.pid?.let { stringResource(R.string.daemon_pid, it) }, socket)
                    Text(
                        subtitle.joinToString(" · "),
                        Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                        fontFamily = FontFamily.Monospace,
                    )
                    Button(
                        actions.restart,
                        Modifier.fillMaxWidth(),
                        enabled = state.available && !state.runtime.busy,
                        cornerRadius = ButtonDefaults.CornerRadius,
                        minHeight = 48.dp,
                        colors = ButtonDefaults.buttonColors(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(MiuixIcons.Refresh, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.restart_daemon))
                        }
                    }
                }
            }
        }
        item {
            SmallTitle(stringResource(R.string.session_standby))
            MiuixSettingGroup {
                BasicComponent(
                    title = stringResource(R.string.traffic),
                    startAction = { Icon(MiuixTaildroidIcons.Traffic, null) },
                    endActions = {
                        Text(
                            state.sessionTraffic(),
                            fontFamily = FontFamily.Monospace,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    },
                )
                BasicComponent(
                    title = stringResource(R.string.standby),
                    startAction = { Icon(MiuixTaildroidIcons.Standby, null) },
                    endActions = { StatusTagMiuix(stringResource(R.string.standard_always_on), StatusTone.NEUTRAL) },
                )
            }
        }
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

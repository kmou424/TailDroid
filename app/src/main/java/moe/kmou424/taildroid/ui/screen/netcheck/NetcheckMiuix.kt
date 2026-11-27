package moe.kmou424.taildroid.ui.screen.netcheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun NetcheckMiuix(
    state: NetcheckUiState,
    actions: NetcheckActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.netcheck),
        back = actions.back,
        refreshing = state.busy,
        refresh = if (state.available) ({ if (!state.busy) actions.run() }) else null,
        actions = {
            MiuixPageIconButton(
                MiuixTaildroidIcons.Refresh,
                stringResource(R.string.run_again),
                actions.run,
                state.available && !state.busy,
            )
        },
    ) {
        val section = state.section()
        item {
            if (section == null) {
                state.emptyState?.let { (title, hint) -> MiuixEmptyState(MiuixTaildroidIcons.Bolt, title, hint) }
            } else {
                MiuixSettingsGroup(section)
            }
        }
        if (state.regions.isNotEmpty()) {
            item {
                SmallTitle(stringResource(R.string.derp_latencies))
                MiuixSettingGroup {
                    state.regions.forEachIndexed { index, (region, duration) ->
                        if (index != 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.region, region))
                                Text(stringResource(R.string.latency_ms, duration / 1e6), style = TaildroidDesignTokens.Numerals)
                            }
                            LinearProgressIndicator(
                                progress = { duration.toFloat() / state.maxLatency },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

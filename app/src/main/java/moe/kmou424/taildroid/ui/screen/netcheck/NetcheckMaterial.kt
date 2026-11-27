package moe.kmou424.taildroid.ui.screen.netcheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialPageIconButton
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun NetcheckMaterial(
    state: NetcheckUiState,
    actions: NetcheckActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.netcheck),
        back = actions.back,
        refreshing = state.busy,
        refresh = if (state.available) ({ if (!state.busy) actions.run() }) else null,
        actions = {
            MaterialPageIconButton(
                Icons.Rounded.Refresh,
                stringResource(R.string.run_again),
                actions.run,
                state.available && !state.busy,
            )
        },
    ) {
        val section = state.section()
        item {
            if (section == null) {
                state.emptyState?.let { (title, hint) -> MaterialEmptyState(Icons.Rounded.Bolt, title, hint) }
            } else {
                ExpressiveSettingsGroup(section)
            }
        }
        if (state.regions.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.derp_latencies),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    SegmentedList(state.regions.size) { index ->
                        val (region, duration) = state.regions[index]
                        ExpressiveRow(index, state.regions.size) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
}

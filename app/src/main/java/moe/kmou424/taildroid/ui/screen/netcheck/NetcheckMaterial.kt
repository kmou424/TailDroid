package moe.kmou424.taildroid.ui.screen.netcheck

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun NetcheckMaterial(
    state: NetcheckUiState,
    actions: NetcheckActions,
) {
    ExpressiveScaffold(stringResource(R.string.netcheck), back = actions.back) {
        item { FilledTonalButton(actions.run, enabled = state.available && !state.busy) { Text(stringResource(R.string.run_again)) } }
        val section = state.section()
        item {
            if (section == null) {
                Text(stringResource(if (state.busy) R.string.loading else R.string.unavailable))
            } else {
                ExpressiveSettingsGroup(section)
            }
        }
        if (state.regions.isNotEmpty()) item { Text(stringResource(R.string.derp_latencies), style = MaterialTheme.typography.titleLarge) }
        items(state.regions) { (region, duration) ->
            TonalCard {
                Text(stringResource(R.string.region, region), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.latency_ms, duration / 1e6), style = TaildroidDesignTokens.Numerals)
                LinearProgressIndicator(progress = { duration.toFloat() / state.maxLatency }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

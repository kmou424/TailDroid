package moe.kmou424.taildroid.ui.screen.netcheck

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun NetcheckMiuix(
    state: NetcheckUiState,
    actions: NetcheckActions,
) {
    MiuixPageScaffold(stringResource(R.string.netcheck), back = actions.back) {
        item { TextButton(stringResource(R.string.run_again), actions.run, enabled = state.available && !state.busy) }
        val section = state.section()
        item {
            if (section == null) {
                Text(stringResource(if (state.busy) R.string.loading else R.string.unavailable))
            } else {
                MiuixSettingsGroup(section)
            }
        }
        if (state.regions.isNotEmpty()) item { SmallTitle(stringResource(R.string.derp_latencies)) }
        items(state.regions) { (region, duration) ->
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Text(stringResource(R.string.region, region))
                Text(stringResource(R.string.latency_ms, duration / 1e6), style = TaildroidDesignTokens.Numerals)
                LinearProgressIndicator(progress = { duration.toFloat() / state.maxLatency })
            }
        }
    }
}

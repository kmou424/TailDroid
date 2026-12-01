package moe.kmou424.taildroid.ui.screen.networkaccess

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

data class NetworkAccessUiState(
    val runtime: RuntimeState,
) {
    fun inboundAccess(actions: NetworkAccessActions): SettingSection {
        val preferences = runtime.preferences
        val enabled = preferences != null && !runtime.busy
        return SettingSection(
            text(R.string.inbound_access),
            listOf(
                SettingEntry.Toggle(text(R.string.ssh), preferences?.ssh == true, enabled) {
                    actions.options(TailscaleOptions(ssh = it))
                },
                SettingEntry.Toggle(text(R.string.shields_up), preferences?.shieldsUp == true, enabled) {
                    actions.options(TailscaleOptions(shieldsUp = it))
                },
            ),
        )
    }
}

data class NetworkAccessActions(
    val back: () -> Unit,
    val options: (TailscaleOptions) -> Unit,
)

@Composable
fun NetworkAccessScreen(
    state: NetworkAccessUiState,
    actions: NetworkAccessActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> NetworkAccessMiuix(state, actions)
        UiMode.Material -> NetworkAccessMaterial(state, actions)
    }
}

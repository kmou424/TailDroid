package moe.kmou424.taildroid.ui.screen.networkaccess

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

data class NetworkAccessUiState(
    val runtime: RuntimeState,
    val editing: Boolean = false,
) {
    fun sections(actions: NetworkAccessActions): List<SettingSection> {
        val preferences = runtime.preferences
        val enabled = preferences != null && !runtime.busy
        return listOf(
            SettingSection(
                text(R.string.dns_access),
                listOf(
                    SettingEntry.Toggle(text(R.string.accept_dns), preferences?.acceptDns == true, enabled) {
                        actions.options(TailscaleOptions(acceptDns = it))
                    },
                    SettingEntry.Toggle(text(R.string.ssh), preferences?.ssh == true, enabled) {
                        actions.options(TailscaleOptions(ssh = it))
                    },
                    SettingEntry.Toggle(text(R.string.shields_up), preferences?.shieldsUp == true, enabled) {
                        actions.options(TailscaleOptions(shieldsUp = it))
                    },
                ),
            ),
            SettingSection(
                text(R.string.control_server_section),
                listOf(
                    if (runtime.module?.socketReady == true) {
                        SettingEntry.Link(
                            text(R.string.control_server),
                            preferences?.controlUrl?.takeIf(String::isNotBlank)?.let(::text),
                            actions.edit,
                        )
                    } else {
                        SettingEntry.Value(text(R.string.control_server), text(R.string.unavailable))
                    },
                ),
            ),
        )
    }

    fun request(actions: NetworkAccessActions) =
        EditRequest(
            text(R.string.control_server),
            runtime.preferences?.controlUrl.orEmpty(),
            text(R.string.control_server_hint),
            actions.login,
        )
}

data class NetworkAccessActions(
    val back: () -> Unit,
    val options: (TailscaleOptions) -> Unit,
    val login: (String) -> Unit,
    val edit: () -> Unit = {},
    val dismiss: () -> Unit = {},
)

@Composable
fun NetworkAccessScreen(
    state: NetworkAccessUiState,
    actions: NetworkAccessActions,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val renderState = state.copy(editing = editing)
    val callbacks = actions.copy(edit = { editing = true }, dismiss = { editing = false })
    when (LocalUiMode.current) {
        UiMode.Miuix -> NetworkAccessMiuix(renderState, callbacks)
        UiMode.Material -> NetworkAccessMaterial(renderState, callbacks)
    }
}

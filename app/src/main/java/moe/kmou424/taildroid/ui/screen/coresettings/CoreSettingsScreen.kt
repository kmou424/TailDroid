package moe.kmou424.taildroid.ui.screen.coresettings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.normalizeLoopbackListen
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

private val draftSaver =
    mapSaver<Map<ConfigKey, String>>(
        save = { draft -> draft.mapKeys { it.key.name } },
        restore = { draft -> draft.entries.associate { ConfigKey.valueOf(it.key) to (it.value as String) } },
    )

@Composable
internal fun CoreSettingsScreen(
    state: CoreSettingsUiState,
    actions: CoreSettingsActions,
    active: Boolean,
) {
    var overrides by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(emptyMap<ConfigKey, String>()) }
    var dialog by rememberSaveable { mutableStateOf<CoreSettingsDialog?>(null) }
    var saving by remember { mutableStateOf(false) }
    val currentDialog = dialog
    val renderState = state.copy(overrides = overrides, dialog = currentDialog, saving = saving)
    val pending = renderState.pendingChanges
    if (state.runtime.module != null && pending != overrides) {
        // Drop saved overrides so later runtime snapshots can update clean fields.
        val resolvedOverrides = overrides
        SideEffect { if (overrides == resolvedOverrides) overrides = pending }
    }
    val goBack: () -> Unit = {
        if (!saving) {
            if (!renderState.dirty) actions.back() else dialog = CoreSettingsDialog.Leave
        }
    }
    BackHandler(enabled = active && (renderState.dirty || saving), onBack = goBack)
    val callbacks =
        actions.copy(
            back = goBack,
            stage = { key, value -> overrides = overrides + (key to value) },
            editListen = { if (renderState.canEditListen(it)) dialog = it },
            stageListen = { raw ->
                val listener = currentDialog?.listener
                if (listener != null && renderState.canEditListen(currentDialog) && renderState.listenError(raw) == null) {
                    overrides = overrides + (listener.key to requireNotNull(normalizeLoopbackListen(raw)))
                    dialog = null
                }
            },
            askSave = { dialog = CoreSettingsDialog.Save },
            dismissDialog = { if (!saving) dialog = null },
            discardAndBack = {
                if (!saving) {
                    overrides = emptyMap()
                    dialog = null
                    actions.back()
                }
            },
            confirmSave = {
                if (!saving && renderState.canSave && pending.isNotEmpty()) {
                    saving = true
                    actions.applyChanges(pending) { completed ->
                        saving = false
                        if (completed) {
                            overrides = emptyMap()
                            dialog = null
                            if (currentDialog == CoreSettingsDialog.Leave) actions.back()
                        }
                    }
                }
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> CoreSettingsMiuix(renderState, callbacks)
        UiMode.Material -> CoreSettingsMaterial(renderState, callbacks)
    }
}

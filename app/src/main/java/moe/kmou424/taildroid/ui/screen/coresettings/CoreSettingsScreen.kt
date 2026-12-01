package moe.kmou424.taildroid.ui.screen.coresettings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.CoreApplyResult
import moe.kmou424.taildroid.core.ModuleConfig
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
    var baseline by remember { mutableStateOf<ModuleConfig?>(null) }
    val config = state.runtime.module?.config
    if (config != null && baseline != config) SideEffect { baseline = config }
    val renderState = state.copy(overrides = overrides, dialog = dialog, saving = saving, draftBaseline = baseline)
    val latestState by rememberUpdatedState(renderState)

    fun currentState() = latestState.copy(overrides = overrides, dialog = dialog, saving = saving)

    val currentDialog = dialog
    val availableDialog = currentDialog?.takeIf(renderState::isDialogAvailable)
    if (currentDialog != availableDialog) SideEffect { if (dialog == currentDialog) dialog = null }
    val pending = renderState.pendingChanges
    if (config != null && pending != overrides) {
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
            stage = { key, value -> if (currentState().canStage(key)) overrides = overrides + (key to value) },
            editListen = { if (currentState().canEditListen(it)) dialog = it },
            stageListen = stageListen@{ raw ->
                val current = currentState()
                val listener = availableDialog?.listener ?: return@stageListen
                if (current.dialog != availableDialog || !current.canEditListen(availableDialog)) return@stageListen
                if (current.listenError(raw) == null) {
                    overrides = overrides + (listener.key to requireNotNull(normalizeLoopbackListen(raw)))
                    dialog = null
                }
            },
            askSave = { dialog = CoreSettingsDialog.Save },
            restart = { if (currentState().canRetryRestart) actions.restart() },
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
                    actions.applyChanges(pending) { result ->
                        saving = false
                        if (result != CoreApplyResult.Failed) {
                            overrides = emptyMap()
                            dialog = null
                            if (result == CoreApplyResult.Saved && currentDialog == CoreSettingsDialog.Leave) actions.back()
                        }
                    }
                }
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> CoreSettingsMiuix(renderState.copy(dialog = availableDialog), callbacks)
        UiMode.Material -> CoreSettingsMaterial(renderState.copy(dialog = availableDialog), callbacks)
    }
}

package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup

@Composable
fun SettingsMiuix(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.settings),
        overlay = { state.request(actions)?.let { MiuixEditDialog(it, actions.endEdit) } },
    ) {
        state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
    }
}

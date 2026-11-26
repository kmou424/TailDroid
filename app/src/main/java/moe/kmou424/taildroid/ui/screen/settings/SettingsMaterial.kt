package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveEditDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup

@Composable
fun SettingsMaterial(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    ExpressiveScaffold(stringResource(R.string.settings), overlay = {
        state.request(actions)?.let { ExpressiveEditDialog(it, actions.endEdit) }
    }) {
        state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
    }
}

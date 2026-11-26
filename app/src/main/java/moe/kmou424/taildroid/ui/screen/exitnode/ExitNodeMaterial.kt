package moe.kmou424.taildroid.ui.screen.exitnode

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup

@Composable
fun ExitNodeMaterial(
    state: ExitNodeUiState,
    actions: ExitNodeActions,
) {
    ExpressiveScaffold(stringResource(R.string.exit_node), back = actions.back) {
        state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
    }
}

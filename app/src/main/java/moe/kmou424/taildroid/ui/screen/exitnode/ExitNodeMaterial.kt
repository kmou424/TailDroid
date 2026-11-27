package moe.kmou424.taildroid.ui.screen.exitnode

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState

@Composable
fun ExitNodeMaterial(
    state: ExitNodeUiState,
    actions: ExitNodeActions,
) {
    ExpressiveScaffold(stringResource(R.string.exit_node), back = actions.back) {
        state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
        if (!state.hasCandidates) {
            item {
                MaterialEmptyState(
                    Icons.Rounded.Public,
                    R.string.empty_exit_nodes,
                    R.string.empty_exit_nodes_hint,
                )
            }
        }
    }
}

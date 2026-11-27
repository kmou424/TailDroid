package moe.kmou424.taildroid.ui.screen.exitnode

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons

@Composable
fun ExitNodeMiuix(
    state: ExitNodeUiState,
    actions: ExitNodeActions,
) {
    MiuixPageScaffold(stringResource(R.string.exit_node), back = actions.back) {
        state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
        if (!state.hasCandidates) {
            item {
                MiuixEmptyState(
                    MiuixTaildroidIcons.Globe,
                    R.string.empty_exit_nodes,
                    R.string.empty_exit_nodes_hint,
                )
            }
        }
    }
}

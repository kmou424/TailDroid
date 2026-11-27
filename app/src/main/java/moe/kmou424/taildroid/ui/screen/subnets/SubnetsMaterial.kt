package moe.kmou424.taildroid.ui.screen.subnets

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Route
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveEditDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState

@Composable
fun SubnetsMaterial(
    state: SubnetsUiState,
    actions: SubnetsActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.subnet_routes),
        back = actions.back,
        overlay = { if (state.editing) ExpressiveEditDialog(state.request(actions), actions.dismiss) },
    ) {
        item { ExpressiveSettingsGroup(state.section(actions)) }
        state.emptyState?.let { (title, hint) ->
            item { MaterialEmptyState(Icons.Rounded.Route, title, hint) }
        }
    }
}

package moe.kmou424.taildroid.ui.screen.subnets

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons

@Composable
fun SubnetsMiuix(
    state: SubnetsUiState,
    actions: SubnetsActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.subnet_routes),
        back = actions.back,
        overlay = { if (state.editing) MiuixEditDialog(state.request(actions), actions.dismiss) },
    ) {
        item { MiuixSettingsGroup(state.section(actions)) }
        state.emptyState?.let { (title, hint) ->
            item { MiuixEmptyState(MiuixTaildroidIcons.Route, title, hint) }
        }
    }
}

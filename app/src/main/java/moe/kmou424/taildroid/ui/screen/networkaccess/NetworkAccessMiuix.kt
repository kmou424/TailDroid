package moe.kmou424.taildroid.ui.screen.networkaccess

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup

@Composable
fun NetworkAccessMiuix(
    state: NetworkAccessUiState,
    actions: NetworkAccessActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.network_access),
        back = actions.back,
        overlay = { if (state.editing) MiuixEditDialog(state.request(actions), actions.dismiss) },
    ) {
        state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
    }
}

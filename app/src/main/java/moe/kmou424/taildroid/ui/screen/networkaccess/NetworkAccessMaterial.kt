package moe.kmou424.taildroid.ui.screen.networkaccess

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup

@Composable
fun NetworkAccessMaterial(
    state: NetworkAccessUiState,
    actions: NetworkAccessActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.network_access),
        back = actions.back,
    ) {
        item { ExpressiveSettingsGroup(state.inboundAccess(actions)) }
    }
}

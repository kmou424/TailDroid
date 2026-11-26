package moe.kmou424.taildroid.ui.screen.doctor

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup

@Composable
fun DoctorMaterial(
    state: DoctorUiState,
    actions: DoctorActions,
) {
    ExpressiveScaffold(stringResource(R.string.doctor), back = actions.back) {
        item { FilledTonalButton(actions.run, enabled = state.available && !state.busy) { Text(stringResource(R.string.run_again)) } }
        item {
            if (state.checks.isEmpty()) {
                Text(stringResource(if (state.busy) R.string.loading else R.string.unavailable))
            } else {
                ExpressiveSettingsGroup(SettingSection(null, state.checks))
            }
        }
    }
}

package moe.kmou424.taildroid.ui.screen.doctor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun DoctorMiuix(
    state: DoctorUiState,
    actions: DoctorActions,
) {
    MiuixPageScaffold(stringResource(R.string.doctor), back = actions.back) {
        item { TextButton(stringResource(R.string.run_again), actions.run, enabled = state.available && !state.busy) }
        item {
            if (state.checks.isEmpty()) {
                Text(stringResource(if (state.busy) R.string.loading else R.string.unavailable))
            } else {
                MiuixSettingsGroup(SettingSection(null, state.checks))
            }
        }
    }
}

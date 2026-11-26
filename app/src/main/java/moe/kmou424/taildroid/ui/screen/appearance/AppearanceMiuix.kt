package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun AppearanceMiuix(
    state: AppearanceUiState,
    actions: AppearanceActions,
) {
    MiuixPageScaffold(stringResource(R.string.appearance), back = actions.back) {
        item { MiuixSettingsGroup(state.styles(actions)) }
        item {
            SmallTitle(stringResource(R.string.accent_color))
            MiuixSettingGroup {
                SwitchPreference(state.settings.keyColor == 0, { actions.seed(0) }, stringResource(R.string.dynamic_wallpaper))
                state.swatches.forEach { (seed, label) ->
                    SwitchPreference(
                        checked = state.settings.keyColor == seed,
                        onCheckedChange = { actions.seed(seed) },
                        title = stringResource(label),
                        startAction = { Box(Modifier.size(24.dp).background(Color(seed), CircleShape)) },
                    )
                }
            }
        }
    }
}

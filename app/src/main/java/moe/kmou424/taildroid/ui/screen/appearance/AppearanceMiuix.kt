package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixChoice
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.miuix.MiuixToggle
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Translate
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppearanceMiuix(
    state: AppearanceUiState,
    actions: AppearanceActions,
) {
    val colors = MiuixTheme.colorScheme
    MiuixPageScaffold(stringResource(R.string.appearance), back = actions.back) {
        item {
            SmallTitle(stringResource(R.string.ui_style))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UiMode.entries.forEach { mode ->
                    val selected = state.settings.uiMode == mode
                    Card(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (selected) Modifier.border(2.dp, colors.primary, RoundedCornerShape(16.dp)) else Modifier)
                            .selectable(selected, role = Role.RadioButton) { actions.ui(mode) },
                        cornerRadius = 16.dp,
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        StyleWireframe(
                            mode,
                            state.settings.floatingBottomBar,
                            state.settings.colorMode,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(if (mode == UiMode.Miuix) R.string.miuix else R.string.material),
                                Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(Modifier.size(18.dp)) {
                                if (selected) Icon(MiuixIcons.Ok, null, Modifier.size(18.dp), tint = colors.primary)
                            }
                        }
                    }
                }
            }
        }
        item {
            SmallTitle(stringResource(R.string.theme_section))
            MiuixSettingGroup {
                MiuixChoice(
                    stringResource(R.string.color_mode),
                    state.colorModes.map { stringResource(it) },
                    state.settings.colorMode.ordinal,
                    leading = { Icon(MiuixTaildroidIcons.Palette, null) },
                ) { actions.color(ColorMode.entries[it]) }
            }
        }
        item {
            SmallTitle(stringResource(R.string.navigation_layout))
            MiuixSettingGroup {
                MiuixToggle(
                    stringResource(R.string.floating_bottom_bar),
                    state.settings.floatingBottomBar,
                    actions.floating,
                    summary = stringResource(R.string.floating_bottom_bar_hint),
                )
            }
        }
        item {
            SmallTitle(stringResource(R.string.language_section))
            MiuixSettingGroup {
                MiuixChoice(
                    stringResource(R.string.app_language),
                    AppLanguage.entries.map { stringResource(it.label) },
                    state.settings.language.ordinal,
                    leading = { Icon(MiuixIcons.Translate, null) },
                ) { actions.language(AppLanguage.entries[it]) }
            }
        }
    }
}

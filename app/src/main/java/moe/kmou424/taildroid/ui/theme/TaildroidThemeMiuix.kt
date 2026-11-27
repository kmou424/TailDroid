package moe.kmou424.taildroid.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

val LocalTaildroidGlass = staticCompositionLocalOf { GlassDefaults.Style }

@Composable
internal fun MiuixTaildroidTheme(
    settings: AppThemeSettings,
    content: @Composable () -> Unit,
) {
    val dark = settings.colorMode.isDark()
    val dynamic =
        remember(settings.keyColor, dark) {
            ThemeController(
                colorSchemeMode = if (dark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight,
                keyColor = settings.keyColor.takeIf { it != 0 }?.let(::Color),
            )
        }
    val colors = dynamic.currentColors()
    val controller =
        if (settings.colorMode == ColorMode.Amoled) {
            remember(colors) {
                ThemeController(
                    colorSchemeMode = ColorSchemeMode.Dark,
                    darkColors = colors.copy(background = Color.Black, surface = Color.Black),
                )
            }
        } else {
            dynamic
        }
    TaildroidThemeScope(UiMode.Miuix, dark) {
        if (supportsMiuixGlass()) {
            val glass = remember(dark) { GlassDefaults.style(dark) }
            CompositionLocalProvider(LocalTaildroidGlass provides glass) { MiuixTheme(controller, content = content) }
        } else {
            MiuixTheme(controller, content = content)
        }
    }
}

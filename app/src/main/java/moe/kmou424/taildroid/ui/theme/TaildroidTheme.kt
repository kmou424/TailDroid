package moe.kmou424.taildroid.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.view.WindowCompat

val LocalUiMode = staticCompositionLocalOf { UiMode.Material }
val LocalTaildroidDarkTheme = staticCompositionLocalOf { false }

@Composable
fun TaildroidTheme(
    settings: AppThemeSettings,
    content: @Composable () -> Unit,
) {
    key(settings.uiMode) {
        when (settings.uiMode) {
            UiMode.Miuix -> MiuixTaildroidTheme(settings, content)
            UiMode.Material -> MaterialTaildroidTheme(settings, content)
        }
    }
}

@Composable
internal fun ColorMode.isDark() =
    when (this) {
        ColorMode.System -> isSystemInDarkTheme()
        ColorMode.Light -> false
        ColorMode.Dark, ColorMode.Amoled -> true
    }

@Composable
internal fun TaildroidThemeScope(
    mode: UiMode,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val activity = LocalActivity.current
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalUiMode provides mode, LocalTaildroidDarkTheme provides dark, content = content)
}

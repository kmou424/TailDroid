package moe.kmou424.taildroid.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.ktx.animateColorScheme
import com.materialkolor.rememberDynamicColorScheme
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

val LocalUiMode = staticCompositionLocalOf { UiMode.Miuix }
val LocalTaildroidDarkTheme = staticCompositionLocalOf { false }
val LocalTaildroidGlass = staticCompositionLocalOf { GlassDefaults.Style }

@Composable
fun TaildroidTheme(
    settings: AppThemeSettings,
    content: @Composable () -> Unit,
) {
    val dark =
        when (settings.colorMode) {
            ColorMode.System -> isSystemInDarkTheme()
            ColorMode.Light -> false
            ColorMode.Dark, ColorMode.Amoled -> true
        }
    val latestContent by rememberUpdatedState(content)
    val retained = remember { movableContentOf { latestContent() } }
    CompositionLocalProvider(LocalUiMode provides settings.uiMode, LocalTaildroidDarkTheme provides dark) {
        when (settings.uiMode) {
            UiMode.Miuix -> MiuixTaildroidTheme(settings, dark, retained)
            UiMode.Material -> MaterialTaildroidTheme(settings, dark, retained)
        }
    }
}

@Composable
private fun MiuixTaildroidTheme(
    settings: AppThemeSettings,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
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
    if (supportsMiuixGlass()) {
        val glass = remember(dark) { GlassDefaults.style(dark) }
        CompositionLocalProvider(LocalTaildroidGlass provides glass) { MiuixTheme(controller, content = content) }
    } else {
        MiuixTheme(controller, content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MaterialTaildroidTheme(
    settings: AppThemeSettings,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val amoled = settings.colorMode == ColorMode.Amoled
    val scheme =
        if (settings.keyColor == 0) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            rememberDynamicColorScheme(seedColor = Color(settings.keyColor), isDark = dark, isAmoled = amoled)
        }
    val adjusted = if (amoled) scheme.copy(background = Color.Black, surface = Color.Black) else scheme
    MaterialExpressiveTheme(
        colorScheme = animateColorScheme(adjusted),
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

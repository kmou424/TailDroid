package moe.kmou424.taildroid.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

val LocalTaildroidGlass = staticCompositionLocalOf { GlassDefaults.Style }

internal fun miuixColorScheme(
    colorMode: ColorMode,
    dark: Boolean,
): Colors =
    if (dark || colorMode == ColorMode.Amoled) {
        val amoled = colorMode == ColorMode.Amoled
        val background = if (amoled) Color.Black else Color(0xFF111216)
        val foreground = Color(0xFFF1F3F8)
        val summary = Color(0xFF959CAD)
        darkColorScheme(
            background = background,
            surface = background,
            surfaceContainer = if (amoled) Color(0xFF14151A) else Color(0xFF1D1F26),
            surfaceContainerHigh = if (amoled) Color(0xFF1F212A) else Color(0xFF282B34),
            surfaceContainerHighest = if (amoled) Color(0xFF272A34) else Color(0xFF313542),
            primary = Color(0xFF2D6EF1),
            onPrimary = Color.White,
            disabledPrimaryButton = Color(0xFF223047),
            disabledOnPrimaryButton = Color(0xFF94B4E0),
            secondaryVariant = Color(0xFF282B34),
            onSecondaryVariant = foreground,
            disabledSecondaryVariant = Color(0xFF242730),
            disabledOnSecondaryVariant = Color(0xFF949CAD),
            onBackground = foreground,
            onSurface = foreground,
            onSurfaceContainer = foreground,
            onSurfaceVariantSummary = summary,
            onSurfaceSecondary = summary,
            dividerLine = Color(0x17FFFFFF),
        )
    } else {
        val background = Color(0xFFF7F7F7)
        val foreground = Color(0xFF111318)
        val summary = Color(0xFF6B7280)
        val secondary = Color(0xFFECEEF2)
        lightColorScheme(
            background = background,
            surface = background,
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFF1F2F5),
            surfaceContainerHighest = Color(0xFFE8EAEE),
            primary = Color(0xFF2C71E8),
            onPrimary = Color.White,
            disabledPrimaryButton = Color(0xFFD6E4FA),
            disabledOnPrimaryButton = Color(0xFF3E5A82),
            secondaryVariant = secondary,
            onSecondaryVariant = foreground,
            disabledSecondaryVariant = secondary,
            disabledOnSecondaryVariant = Color(0xFF5A6270),
            onBackground = foreground,
            onSurface = foreground,
            onSurfaceContainer = foreground,
            onSurfaceVariantSummary = summary,
            onSurfaceSecondary = summary,
            dividerLine = Color(0x14111318),
        )
    }

@Composable
internal fun MiuixTaildroidTheme(
    settings: AppThemeSettings,
    content: @Composable () -> Unit,
) {
    val dark = settings.colorMode.isDark()
    val controller =
        remember(settings.colorMode, dark) {
            ThemeController(
                colorSchemeMode = if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light,
                lightColors = miuixColorScheme(ColorMode.Light, dark = false),
                darkColors = miuixColorScheme(settings.colorMode, dark = true),
            )
        }
    TaildroidThemeScope(UiMode.Miuix, dark, settings.colorMode) {
        if (supportsMiuixGlass()) {
            val glass = remember(dark) { GlassDefaults.style(dark) }
            CompositionLocalProvider(LocalTaildroidGlass provides glass) { MiuixTheme(controller, content = content) }
        } else {
            MiuixTheme(controller, content = content)
        }
    }
}

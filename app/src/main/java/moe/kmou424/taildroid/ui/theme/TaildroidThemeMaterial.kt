package moe.kmou424.taildroid.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot

internal fun materialSeedColorScheme(
    seedColor: Int,
    dark: Boolean,
    amoled: Boolean,
): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seedColor), isDark = dark, contrastLevel = 0.0, specVersion = ColorSpec.SpecVersion.SPEC_2025)
    val roles = MaterialDynamicColors()

    fun DynamicColor.color() = Color(getArgb(scheme))

    return ColorScheme(
        primary = roles.primary.color(),
        onPrimary = roles.onPrimary.color(),
        primaryContainer = roles.primaryContainer.color(),
        onPrimaryContainer = roles.onPrimaryContainer.color(),
        inversePrimary = roles.inversePrimary.color(),
        secondary = roles.secondary.color(),
        onSecondary = roles.onSecondary.color(),
        secondaryContainer = roles.secondaryContainer.color(),
        onSecondaryContainer = roles.onSecondaryContainer.color(),
        tertiary = roles.tertiary.color(),
        onTertiary = roles.onTertiary.color(),
        tertiaryContainer = roles.tertiaryContainer.color(),
        onTertiaryContainer = roles.onTertiaryContainer.color(),
        background = roles.background.color(),
        onBackground = roles.onBackground.color(),
        surface = roles.surface.color(),
        onSurface = roles.onSurface.color(),
        surfaceVariant = roles.surfaceVariant.color(),
        onSurfaceVariant = roles.onSurfaceVariant.color(),
        surfaceTint = roles.surfaceTint.color(),
        inverseSurface = roles.inverseSurface.color(),
        inverseOnSurface = roles.inverseOnSurface.color(),
        error = roles.error.color(),
        onError = roles.onError.color(),
        errorContainer = roles.errorContainer.color(),
        onErrorContainer = roles.onErrorContainer.color(),
        outline = roles.outline.color(),
        outlineVariant = roles.outlineVariant.color(),
        scrim = roles.scrim.color(),
        surfaceBright = roles.surfaceBright.color(),
        surfaceDim = roles.surfaceDim.color(),
        surfaceContainer = roles.surfaceContainer.color(),
        surfaceContainerHigh = roles.surfaceContainerHigh.color(),
        surfaceContainerHighest = roles.surfaceContainerHighest.color(),
        surfaceContainerLow = roles.surfaceContainerLow.color(),
        surfaceContainerLowest = roles.surfaceContainerLowest.color(),
        primaryFixed = roles.primaryFixed.color(),
        primaryFixedDim = roles.primaryFixedDim.color(),
        onPrimaryFixed = roles.onPrimaryFixed.color(),
        onPrimaryFixedVariant = roles.onPrimaryFixedVariant.color(),
        secondaryFixed = roles.secondaryFixed.color(),
        secondaryFixedDim = roles.secondaryFixedDim.color(),
        onSecondaryFixed = roles.onSecondaryFixed.color(),
        onSecondaryFixedVariant = roles.onSecondaryFixedVariant.color(),
        tertiaryFixed = roles.tertiaryFixed.color(),
        tertiaryFixedDim = roles.tertiaryFixedDim.color(),
        onTertiaryFixed = roles.onTertiaryFixed.color(),
        onTertiaryFixedVariant = roles.onTertiaryFixedVariant.color(),
    ).withAmoledSurfaces(amoled)
}

private fun ColorScheme.withAmoledSurfaces(amoled: Boolean): ColorScheme =
    if (amoled) {
        copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0E1015),
            surfaceContainer = Color(0xFF161820),
            surfaceContainerHigh = Color(0xFF1E212B),
            surfaceContainerHighest = Color(0xFF282B36),
        )
    } else {
        this
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialTaildroidTheme(
    settings: AppThemeSettings,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = settings.colorMode.isDark()
    val amoled = settings.colorMode == ColorMode.Amoled
    val scheme =
        if (settings.keyColor == 0) {
            val wallpaper = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            wallpaper.withAmoledSurfaces(amoled)
        } else {
            remember(settings.keyColor, dark, amoled) { materialSeedColorScheme(settings.keyColor, dark, amoled) }
        }
    TaildroidThemeScope(UiMode.Material, dark, settings.colorMode) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

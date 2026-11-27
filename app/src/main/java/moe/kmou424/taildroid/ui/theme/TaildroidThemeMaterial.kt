package moe.kmou424.taildroid.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.ktx.animateColorScheme
import com.materialkolor.rememberDynamicColorScheme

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
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            rememberDynamicColorScheme(seedColor = Color(settings.keyColor), isDark = dark, isAmoled = amoled)
        }
    val adjusted = if (amoled) scheme.copy(background = Color.Black, surface = Color.Black) else scheme
    TaildroidThemeScope(UiMode.Material, dark) {
        MaterialExpressiveTheme(
            colorScheme = animateColorScheme(adjusted),
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

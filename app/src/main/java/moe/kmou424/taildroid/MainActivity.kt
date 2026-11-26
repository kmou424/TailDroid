package moe.kmou424.taildroid

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.ui.TaildroidApp
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.TaildroidTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<TaildroidViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.auto(0, 0), SystemBarStyle.auto(0, 0))
        setContent { TaildroidContent(model) { settings -> TaildroidApp(settings, model) } }
    }
}

@Composable
fun ComponentActivity.TaildroidContent(
    model: TaildroidViewModel,
    content: @Composable (moe.kmou424.taildroid.ui.theme.AppThemeSettings) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(model) {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { model.poll() }
            launch { model.notices.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
        }
    }
    val settings by model.appearance.collectAsStateWithLifecycle()
    settings?.let { appearance ->
        TaildroidTheme(appearance) {
            val lightBars = !LocalTaildroidDarkTheme.current
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            content(appearance)
        }
    }
}

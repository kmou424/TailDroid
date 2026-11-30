package moe.kmou424.taildroid

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.ui.TaildroidApp
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.AppThemeSettings

class MainActivity : ComponentActivity() {
    private val model by viewModels<TaildroidViewModel>()
    private var homeReset by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        homeReset = savedInstanceState?.getInt(HOME_RESET) ?: 0
        if (savedInstanceState == null) handleLaunchIntent(intent)
        enableEdgeToEdge(SystemBarStyle.auto(0, 0), SystemBarStyle.auto(0, 0))
        window?.isNavigationBarContrastEnforced = false
        setContent { TaildroidContent(model) { settings -> TaildroidApp(settings, model, homeReset) { it.apply(this) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(HOME_RESET, homeReset)
    }

    private fun handleLaunchIntent(intent: Intent) {
        setIntent(intent)
        if (intent.action == TileService.ACTION_QS_TILE_PREFERENCES) homeReset++
    }

    private companion object {
        const val HOME_RESET = "homeReset"
    }
}

@Composable
fun ComponentActivity.TaildroidContent(
    model: TaildroidViewModel,
    content: @Composable (AppThemeSettings) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(model, context) {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.refresh()
            launch { model.notices.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
        }
    }
    val settings by model.appearance.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val language = androidx.compose.runtime.remember(context, configuration) { AppLanguage.current(context) }
    settings?.let { content(it.copy(language = language)) }
}

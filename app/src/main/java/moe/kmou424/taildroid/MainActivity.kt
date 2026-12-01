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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.kmou424.taildroid.transfer.TaildropReceivedReceiver
import moe.kmou424.taildroid.ui.HomeRequest
import moe.kmou424.taildroid.ui.TaildroidApp
import moe.kmou424.taildroid.ui.component.bottombar.Tab
import moe.kmou424.taildroid.ui.openWeb
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.AppThemeSettings

class MainActivity : ComponentActivity() {
    private val model by viewModels<TaildroidViewModel>()
    private var homeRequest by mutableStateOf<HomeRequest?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleLaunchIntent(intent)
        } else {
            homeRequest =
                savedInstanceState.getString(HOME_TAB)?.let { HomeRequest(savedInstanceState.getInt(HOME_RESET), Tab.valueOf(it)) }
        }
        enableEdgeToEdge(SystemBarStyle.auto(0, 0), SystemBarStyle.auto(0, 0))
        window?.isNavigationBarContrastEnforced = false
        setContent { TaildroidContent(model) { settings -> TaildroidApp(settings, model, homeRequest) { it.apply(this) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        homeRequest?.let {
            outState.putInt(HOME_RESET, it.id)
            outState.putString(HOME_TAB, it.tab.name)
        }
    }

    private fun handleLaunchIntent(intent: Intent) {
        setIntent(intent)
        val tab =
            when (intent.action) {
                TileService.ACTION_QS_TILE_PREFERENCES -> Tab.Overview
                TaildropReceivedReceiver.ACTION_OPEN_TAILDROP -> Tab.Taildrop
                else -> return
            }
        homeRequest = HomeRequest((homeRequest?.id ?: 0) + 1, tab)
    }

    private companion object {
        const val HOME_RESET = "homeReset"
        const val HOME_TAB = "homeTab"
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
            launch {
                var fastTicks = 0
                while (true) {
                    val state = model.runtime.value
                    if (!state.awaitingAuth) fastTicks = 0
                    val interval = foregroundRefreshIntervalMs(state, fastTicks)
                    val faster =
                        withTimeoutOrNull(interval) {
                            model.runtime.first {
                                if (!it.awaitingAuth) fastTicks = 0
                                foregroundRefreshIntervalMs(it, fastTicks) < interval
                            }
                        }
                    val stillAwaitingAuth = state.awaitingAuth && model.runtime.value.awaitingAuth
                    if (faster == null && stillAwaitingAuth && fastTicks < FOREGROUND_FAST_AUTH_TICKS) {
                        fastTicks++
                    }
                    model.refreshSilently()
                }
            }
            launch { model.notices.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
            launch { model.authUrls.collect(context::openWeb) }
        }
    }
    val settings by model.appearance.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val language = androidx.compose.runtime.remember(context, configuration) { AppLanguage.current(context) }
    settings?.let { content(it.copy(language = language)) }
}

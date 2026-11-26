package moe.kmou424.taildroid.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.TaildroidViewModel
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.ui.component.LocalBottomOverlay
import moe.kmou424.taildroid.ui.component.LocalExternalBottomBar
import moe.kmou424.taildroid.ui.component.bottombar.BottomBar
import moe.kmou424.taildroid.ui.component.bottombar.Tab
import moe.kmou424.taildroid.ui.component.bottombar.TaildroidNavigationRail
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import moe.kmou424.taildroid.ui.screen.about.AboutActions
import moe.kmou424.taildroid.ui.screen.about.AboutScreen
import moe.kmou424.taildroid.ui.screen.about.AboutUiState
import moe.kmou424.taildroid.ui.screen.about.Notice
import moe.kmou424.taildroid.ui.screen.accounts.AccountsActions
import moe.kmou424.taildroid.ui.screen.accounts.AccountsScreen
import moe.kmou424.taildroid.ui.screen.accounts.AccountsUiState
import moe.kmou424.taildroid.ui.screen.appearance.AppearanceActions
import moe.kmou424.taildroid.ui.screen.appearance.AppearanceScreen
import moe.kmou424.taildroid.ui.screen.appearance.AppearanceUiState
import moe.kmou424.taildroid.ui.screen.doctor.DoctorActions
import moe.kmou424.taildroid.ui.screen.doctor.DoctorScreen
import moe.kmou424.taildroid.ui.screen.doctor.DoctorUiState
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeActions
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeScreen
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeUiState
import moe.kmou424.taildroid.ui.screen.logs.LogsActions
import moe.kmou424.taildroid.ui.screen.logs.LogsScreen
import moe.kmou424.taildroid.ui.screen.logs.LogsUiState
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckActions
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckScreen
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckUiState
import moe.kmou424.taildroid.ui.screen.overview.OverviewActions
import moe.kmou424.taildroid.ui.screen.overview.OverviewScreen
import moe.kmou424.taildroid.ui.screen.overview.OverviewUiState
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailActions
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailScreen
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailUiState
import moe.kmou424.taildroid.ui.screen.peers.PeersActions
import moe.kmou424.taildroid.ui.screen.peers.PeersScreen
import moe.kmou424.taildroid.ui.screen.peers.PeersUiState
import moe.kmou424.taildroid.ui.screen.settings.SettingsActions
import moe.kmou424.taildroid.ui.screen.settings.SettingsPage
import moe.kmou424.taildroid.ui.screen.settings.SettingsScreen
import moe.kmou424.taildroid.ui.screen.settings.SettingsUiState
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsActions
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsScreen
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsUiState
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropActions
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropScreen
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropUiState
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavController
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

@Serializable
private sealed interface Route : NavKey {
    @Serializable
    data object Home : Route

    @Serializable
    data class Detail(
        val peer: String,
    ) : Route

    @Serializable
    data class Settings(
        val page: SettingsPage,
    ) : Route

    @Serializable
    data class License(
        val notice: Notice,
    ) : Route
}

private val expressiveTransition =
    navGraphicsTransition(opaqueDepth = 1.1f) { scope ->
        val depth = scope.relativeDepth.coerceIn(-1f, 1f)
        val direction = if (scope.layoutDirection == LayoutDirection.Ltr) 1 else -1
        translationX = -depth * 36.dp.toPx() * direction
        alpha = (1f - abs(depth) * 1.6f).coerceIn(0f, 1f)
    }

@Composable
fun TaildroidApp(
    appearance: AppThemeSettings,
    model: TaildroidViewModel,
) {
    val navigator = rememberNavController<Route>(Route.Home)
    val pager = rememberPagerState { Tab.entries.size }
    val context = LocalContext.current
    val state by model.runtime.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var chosenFiles by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var directTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var askNotifications by rememberSaveable { mutableStateOf(true) }
    val pickDocuments =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                val target = directTarget
                if (target == null) chosenFiles = uris.map(Uri::toString) else model.send(uris, target)
            }
            directTarget = null
        }
    val permissions =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pickDocuments.launch(arrayOf("*/*"))
        }
    val pick: (Peer?) -> Unit = { peer ->
        directTarget = peer?.target
        if (askNotifications &&
            Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications = false
            permissions.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            pickDocuments.launch(arrayOf("*/*"))
        }
    }
    val select: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it) } }
    val page: (SettingsPage) -> Unit = { navigator.push(Route.Settings(it)) }
    val miuix = LocalUiMode.current == UiMode.Miuix
    val surface = if (miuix) MiuixTheme.colorScheme.surface else MaterialTheme.colorScheme.surface

    Box(Modifier.fillMaxSize().background(surface)) {
        NavDisplay(
            navController = navigator,
            transition = if (miuix) NavTransitions.MiuixDefault else expressiveTransition,
            effects = NavDisplayEffects(enableCornerClip = miuix, dimAmount = if (miuix) 0.3f else 0f, backdropColor = surface),
        ) {
            entry<Route.Home> {
                TabHost(pager, select, surface) { index ->
                    val active = navigator.backStack.lastOrNull() == Route.Home && pager.settledPage == index
                    when (Tab.entries[index]) {
                        Tab.Overview ->
                            OverviewScreen(
                                OverviewUiState(state),
                                OverviewActions(
                                    model::refresh,
                                    model::power,
                                    model::restartDaemon,
                                    model::installModule,
                                    { page(SettingsPage.Doctor) },
                                    { select(Tab.Peers.ordinal) },
                                    { page(SettingsPage.ExitNode) },
                                    { page(SettingsPage.Netcheck) },
                                    context::copyText,
                                    context::openWeb,
                                ),
                            )
                        Tab.Peers ->
                            PeersScreen(
                                PeersUiState(state.peers, state.refreshing),
                                PeersActions(model::refresh, { navigator.push(Route.Detail(it.id)) }),
                            )
                        Tab.Taildrop -> {
                            LaunchedEffect(active, state.taildropDir, state.module != null) {
                                if (active && state.module != null) model.recentFiles()
                            }
                            TaildropScreen(
                                TaildropUiState(
                                    state.taildropDir,
                                    state.module?.socketReady == true,
                                    state.foregroundReceive,
                                    state.busy,
                                    state.received,
                                    state.peers.filter { it.online && it.target != null },
                                    chosenFiles.isNotEmpty() && active,
                                ),
                                TaildropActions(
                                    receive = model::receiveOnce,
                                    foreground = model::setForegroundReceive,
                                    pick = { pick(null) },
                                    open = model::open,
                                    select = { peer ->
                                        peer.target?.let { model.send(chosenFiles.map(Uri::parse), it) }
                                        chosenFiles = emptyList()
                                    },
                                    dismiss = { chosenFiles = emptyList() },
                                ),
                            )
                        }
                        Tab.Settings -> {
                            LaunchedEffect(active, state.module?.socketReady) {
                                if (active && state.module?.socketReady == true) model.fetchPreferences()
                            }
                            SettingsScreen(
                                SettingsUiState(state),
                                SettingsActions(page, model::setOptions, model::setConfig, model::addAccount),
                            )
                        }
                    }
                }
            }
            entry<Route.Detail> { route ->
                val peer = state.peers.firstOrNull { it.id == route.peer }
                PeerDetailScreen(
                    PeerDetailUiState(peer, state.tailscale?.exitNode?.id == route.peer, state.ping[route.peer], state.busy),
                    PeerDetailActions(
                        { navigator.pop() },
                        context::copyText,
                        model::ping,
                        { model.setOptions(TailscaleOptions(exitNode = it)) },
                    ) { pick(it) },
                )
            }
            entry<Route.Settings> { route -> SettingsDestination(route.page, navigator, appearance, state, model) }
            entry<Route.License> { route ->
                var content by androidx.compose.runtime.remember(route.notice) { mutableStateOf<String?>(null) }
                val resources = LocalResources.current
                val unavailable = stringResource(R.string.unavailable)
                LaunchedEffect(route.notice, resources, unavailable) {
                    content =
                        try {
                            route.notice.asset?.let { model.asset(it) } ?: withContext(Dispatchers.IO) {
                                resources
                                    .openRawResource(
                                        R.raw.aboutlibraries,
                                    ).bufferedReader()
                                    .use { dependencyNotices(it.readText()) }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            unavailable
                        }
                }
                AboutScreen(AboutUiState(state.module, route.notice, content), AboutActions({ navigator.pop() }) {})
            }
        }
    }
}

@Composable
private fun SettingsDestination(
    page: SettingsPage,
    navigator: NavController,
    appearance: AppThemeSettings,
    state: RuntimeState,
    model: TaildroidViewModel,
) {
    val context = LocalContext.current
    val back: () -> Unit = { navigator.pop() }
    val socket = state.module?.socketReady == true
    val module = state.module != null
    LaunchedEffect(page, socket, module) {
        when (page) {
            SettingsPage.Accounts -> if (socket) model.accounts()
            SettingsPage.ExitNode, SettingsPage.Subnets -> if (socket) model.fetchPreferences()
            SettingsPage.Netcheck -> if (socket) model.netcheck()
            SettingsPage.Doctor -> if (module) model.doctor()
            SettingsPage.Logs -> if (module) model.logs(LogSource.Daemon)
            else -> Unit
        }
    }
    when (page) {
        SettingsPage.Appearance ->
            AppearanceScreen(
                AppearanceUiState(appearance),
                AppearanceActions(back, model::setUiMode, model::setColorMode, model::setKeyColor),
            )
        SettingsPage.Accounts ->
            AccountsScreen(
                AccountsUiState(
                    state.accounts,
                    socket,
                    state.busy,
                ),
                AccountsActions(back, model::accounts, model::changeAccount, {
                    model.addAccount()
                }, model::logout),
            )
        SettingsPage.ExitNode ->
            ExitNodeScreen(
                ExitNodeUiState(
                    peers = state.peers,
                    active = state.tailscale?.exitNode,
                    preferences = state.preferences,
                    busy = state.busy,
                ),
                ExitNodeActions(back, model::setOptions),
            )
        SettingsPage.Subnets -> SubnetsScreen(SubnetsUiState(state.preferences, state.busy), SubnetsActions(back, model::setOptions))
        SettingsPage.Netcheck -> NetcheckScreen(NetcheckUiState(state.netcheck, state.busy, socket), NetcheckActions(back, model::netcheck))
        SettingsPage.Doctor -> DoctorScreen(DoctorUiState(state.doctor, state.busy, module), DoctorActions(back, model::doctor))
        SettingsPage.Logs ->
            LogsScreen(
                LogsUiState(state.logs, state.busy, module),
                LogsActions(back, model::logs, context::copyText, context::shareText),
            )
        SettingsPage.About -> AboutScreen(AboutUiState(state.module), AboutActions(back) { navigator.push(Route.License(it)) })
    }
}

@Composable
private fun TabHost(
    pager: PagerState,
    select: (Int) -> Unit,
    surface: Color,
    page: @Composable (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        when {
            wide ->
                Row(Modifier.fillMaxSize()) {
                    TaildroidNavigationRail(pager.currentPage, select)
                    HorizontalPager(pager, Modifier.weight(1f), pageContent = { page(it) })
                }
            LocalUiMode.current == UiMode.Miuix && supportsMiuixGlass() -> {
                val backdrop = rememberLayerBackdrop()
                CompositionLocalProvider(LocalBottomOverlay provides 85.dp) {
                    HorizontalPager(pager, Modifier.fillMaxSize().layerBackdrop(backdrop).background(surface), pageContent = { page(it) })
                }
                BottomBar(
                    pager.currentPage,
                    select,
                    Modifier
                        .align(
                            Alignment.BottomCenter,
                        ).navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .widthIn(max = 500.dp),
                    backdrop,
                )
            }
            else ->
                Column(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalExternalBottomBar provides true) {
                        HorizontalPager(pager, Modifier.weight(1f), pageContent = { page(it) })
                    }
                    BottomBar(pager.currentPage, select)
                }
        }
    }
}

private fun dependencyNotices(json: String): String {
    val catalog = Json.parseToJsonElement(json).jsonObject
    val artifacts = catalog.getValue("libraries").jsonArray
    val licenses = catalog.getValue("licenses").jsonObject
    return buildString {
        artifacts.forEach { entry ->
            val data = entry.jsonObject
            val licenseIds = data["licenses"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
            appendLine("${data.getValue("uniqueId").jsonPrimitive.content} ${data.getValue("artifactVersion").jsonPrimitive.content}")
            if (licenseIds.isNotEmpty()) appendLine(licenseIds.joinToString())
            appendLine()
        }
        licenses.forEach { (id, entry) ->
            val item = entry.jsonObject
            appendLine(id)
            appendLine(item["content"]?.jsonPrimitive?.content ?: item["url"]?.jsonPrimitive?.content.orEmpty())
            appendLine()
        }
    }
}

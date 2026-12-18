package moe.kmou424.taildroid.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.TaildroidViewModel
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.hasNotificationPermission
import moe.kmou424.taildroid.core.markInitialNotificationPrompt
import moe.kmou424.taildroid.core.openNotificationSettings
import moe.kmou424.taildroid.transfer.taildropArrivalFlow
import moe.kmou424.taildroid.ui.component.bottombar.Tab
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
import moe.kmou424.taildroid.ui.screen.coresettings.CoreSettingsActions
import moe.kmou424.taildroid.ui.screen.coresettings.CoreSettingsScreen
import moe.kmou424.taildroid.ui.screen.coresettings.CoreSettingsUiState
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeActions
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeScreen
import moe.kmou424.taildroid.ui.screen.exitnode.ExitNodeUiState
import moe.kmou424.taildroid.ui.screen.logs.LogsActions
import moe.kmou424.taildroid.ui.screen.logs.LogsScreen
import moe.kmou424.taildroid.ui.screen.logs.LogsUiState
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckActions
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckScreen
import moe.kmou424.taildroid.ui.screen.netcheck.NetcheckUiState
import moe.kmou424.taildroid.ui.screen.networkaccess.NetworkAccessActions
import moe.kmou424.taildroid.ui.screen.networkaccess.NetworkAccessScreen
import moe.kmou424.taildroid.ui.screen.networkaccess.NetworkAccessUiState
import moe.kmou424.taildroid.ui.screen.overview.OverviewActions
import moe.kmou424.taildroid.ui.screen.overview.OverviewScreen
import moe.kmou424.taildroid.ui.screen.overview.OverviewUiState
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailActions
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailScreen
import moe.kmou424.taildroid.ui.screen.peerdetail.PeerDetailUiState
import moe.kmou424.taildroid.ui.screen.peers.PeersActions
import moe.kmou424.taildroid.ui.screen.peers.PeersScreen
import moe.kmou424.taildroid.ui.screen.peers.PeersUiState
import moe.kmou424.taildroid.ui.screen.peers.namedPeers
import moe.kmou424.taildroid.ui.screen.peers.peerDnsSuffix
import moe.kmou424.taildroid.ui.screen.runtime.RuntimeActions
import moe.kmou424.taildroid.ui.screen.runtime.RuntimeScreen
import moe.kmou424.taildroid.ui.screen.runtime.RuntimeUiState
import moe.kmou424.taildroid.ui.screen.settings.SettingsActions
import moe.kmou424.taildroid.ui.screen.settings.SettingsPage
import moe.kmou424.taildroid.ui.screen.settings.SettingsScreen
import moe.kmou424.taildroid.ui.screen.settings.SettingsUiState
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelActions
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelScreen
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelUiState
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsActions
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsScreen
import moe.kmou424.taildroid.ui.screen.subnets.SubnetsUiState
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropActions
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropScreen
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropUiState
import moe.kmou424.taildroid.ui.shell.MaterialShell
import moe.kmou424.taildroid.ui.shell.MiuixShell
import moe.kmou424.taildroid.ui.shell.Route
import moe.kmou424.taildroid.ui.shell.rememberShellState
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.UiMode

internal data class HomeRequest(
    val id: Int,
    val tab: Tab,
)

@Composable
internal fun TaildroidApp(
    appearance: AppThemeSettings,
    model: TaildroidViewModel,
    homeRequest: HomeRequest?,
    setLanguage: (AppLanguage) -> Unit,
) {
    val navigation = rememberShellState()
    var appliedHomeReset by rememberSaveable { mutableIntStateOf(0) }
    var taildropRefresh by rememberSaveable { mutableIntStateOf(0) }
    val resetRequest = homeRequest?.takeUnless { it.id == appliedHomeReset }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by model.runtime.collectAsStateWithLifecycle()
    val peerLatencies by model.peerLatencies.collectAsStateWithLifecycle()
    val probingPeers by model.probingPeers.collectAsStateWithLifecycle()
    val livePing by model.livePing.collectAsStateWithLifecycle()
    var chosenFiles by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var directPeerId by rememberSaveable { mutableStateOf<String?>(null) }
    val pickDocuments =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                val peerId = directPeerId
                if (peerId == null) chosenFiles = uris.map(Uri::toString) else model.sendToPickedPeer(uris, peerId)
            }
            directPeerId = null
        }
    val notificationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            model.syncNotificationPermission(context.hasNotificationPermission())
        }
    LaunchedEffect(Unit) {
        val enabled = context.hasNotificationPermission()
        model.syncNotificationPermission(enabled)
        if (Build.VERSION.SDK_INT >= 33 && !enabled && context.markInitialNotificationPrompt()) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val lifecycle = lifecycleOwner.lifecycle
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) model.syncNotificationPermission(context.hasNotificationPermission())
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val pick: (Peer?) -> Unit = { peer ->
        directPeerId = peer?.id
        pickDocuments.launch(arrayOf("*/*"))
    }
    val tabs: @Composable (Tab, Boolean, (Int) -> Unit, (Route) -> Unit) -> Unit = { tab, active, select, push ->
        val page: (SettingsPage) -> Unit = { push(Route.settings(it)) }
        when (tab) {
            Tab.Overview ->
                OverviewScreen(
                    OverviewUiState(state),
                    OverviewActions(
                        model::refresh,
                        model::power,
                        model::signIn,
                        { page(SettingsPage.Runtime) },
                        { page(SettingsPage.Appearance) },
                        { select(Tab.Peers.ordinal) },
                        { page(SettingsPage.ExitNode) },
                        context::copyText,
                        context::openWeb,
                        cancelLogin = model::cancelPendingLogin,
                        openNotificationSettings = context::openNotificationSettings,
                    ),
                )
            Tab.Peers ->
                PeersScreen(
                    PeersUiState(
                        remember(state.tailscale) { state.tailscale.namedPeers() },
                        state.refreshing,
                        latencies = peerLatencies,
                        probingPeers = probingPeers,
                        users = state.users,
                    ),
                    PeersActions(
                        refresh = model::refresh,
                        open = { push(Route.detail(it.id)) },
                        onVisiblePeersChanged = model::syncVisiblePeersForProbing,
                        onStopProbing = model::stopPeerListProbing,
                    ),
                    active = active,
                )
            Tab.Taildrop -> {
                val lifecycle = lifecycleOwner.lifecycle
                LaunchedEffect(lifecycle, active, state.taildropDir, state.module != null, taildropRefresh) {
                    if (active && state.module != null) {
                        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            context.taildropArrivalFlow().conflate().collect { model.refreshRecentFiles() }
                        }
                    }
                }
                TaildropScreen(
                    TaildropUiState(
                        state.taildropDir,
                        state.module?.socketReady == true,
                        state.taildropAutoReceive,
                        state.busy,
                        state.received,
                        state.tailscale?.taildropTargets.orEmpty(),
                        chosenFiles.isNotEmpty() && active,
                        settingsEnabled = state.module != null,
                        autoReceiveSupported = state.autoReceiveSupported,
                    ),
                    TaildropActions(
                        receive = model::receiveOnce,
                        setAutoReceive = model::setTaildropAutoReceive,
                        setFolder = { model.setConfig(ConfigKey.TAILDROP_DIR, it) },
                        pick = { pick(null) },
                        open = model::open,
                        locate = model::locate,
                        delete = model::deleteReceived,
                        select = { peer ->
                            model.sendToPickedPeer(chosenFiles.map(Uri::parse), peer.id)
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
                    SettingsUiState(state, appearance),
                    SettingsActions(page),
                )
            }
        }
    }
    val destination: @Composable (Route, Boolean, () -> Unit, (Route) -> Unit) -> Unit = { route, active, back, push ->
        when (route.kind) {
            Route.Kind.Home -> Unit
            Route.Kind.Detail -> {
                val peer = state.peerById(route.value)
                PeerDetailScreen(
                    PeerDetailUiState(
                        peer = peer,
                        dnsSuffix = state.tailscale.peerDnsSuffix,
                        activeExitNode = state.tailscale?.exitNode?.id == route.value,
                        busy = state.busy,
                        cachedLatency = peerLatencies[route.value],
                        livePing = livePing,
                        selfUserId = state.tailscale?.self?.userId ?: 0L,
                        owner = peer?.let { state.users[it.userId] },
                        selfSystemInfo = state.selfSystemInfo,
                        tailscaleVersion = state.tailscaleVersion,
                        tailnet =
                            state.tailscale
                                ?.tailnet
                                ?.name
                                .orEmpty(),
                    ),
                    PeerDetailActions(
                        back = back,
                        copy = context::copyText,
                        startLivePing = model::startLivePing,
                        stopLivePing = model::stopLivePing,
                        closeLivePing = { model.closeLivePing(route.value) },
                        exitNode = { model.setOptions(TailscaleOptions(exitNode = it)) },
                        send = { pick(it) },
                    ),
                    active = active,
                )
            }
            Route.Kind.Settings ->
                SettingsDestination(SettingsPage.valueOf(route.value), active, back, push, appearance, state, model, setLanguage)
            Route.Kind.License -> {
                val notice = Notice.valueOf(route.value)
                var content by androidx.compose.runtime.remember(notice) { mutableStateOf<String?>(null) }
                val resources = LocalResources.current
                val unavailable = stringResource(R.string.unavailable)
                LaunchedEffect(notice, resources, unavailable) {
                    content =
                        try {
                            notice.asset?.let { model.asset(it) } ?: withContext(Dispatchers.IO) {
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
                AboutScreen(AboutUiState(state, notice, content), AboutActions(back) {})
            }
        }
    }
    key(appearance.uiMode) {
        val onHomeReset: (HomeRequest) -> Unit = {
            appliedHomeReset = it.id
            if (it.tab == Tab.Taildrop) taildropRefresh = it.id
        }
        when (appearance.uiMode) {
            UiMode.Miuix -> MiuixShell(appearance, navigation, resetRequest, onHomeReset, tabs, destination)
            UiMode.Material -> MaterialShell(appearance, navigation, resetRequest, onHomeReset, tabs, destination)
        }
    }
}

@Composable
private fun SettingsDestination(
    page: SettingsPage,
    active: Boolean,
    back: () -> Unit,
    push: (Route) -> Unit,
    appearance: AppThemeSettings,
    state: RuntimeState,
    model: TaildroidViewModel,
    setLanguage: (AppLanguage) -> Unit,
) {
    val context = LocalContext.current
    val socket = state.module?.socketReady == true
    val module = state.module != null
    LaunchedEffect(page, active, socket, module) {
        if (!active) return@LaunchedEffect
        when (page) {
            SettingsPage.Accounts ->
                if (socket) {
                    if (state.preferences == null) model.fetchPreferences()
                    model.accounts()
                }
            SettingsPage.CoreSettings -> if (socket && state.preferences == null) model.fetchPreferences()
            SettingsPage.ExitNode, SettingsPage.Subnets, SettingsPage.NetworkAccess -> if (socket) model.fetchPreferences()
            SettingsPage.SplitTunnel -> model.loadInstalledApps()
            SettingsPage.Netcheck -> if (socket) model.netcheck()
            SettingsPage.Logs -> if (module) model.logs(LogSource.Daemon)
            else -> Unit
        }
    }
    when (page) {
        SettingsPage.Appearance ->
            AppearanceScreen(
                AppearanceUiState(appearance),
                AppearanceActions(
                    back,
                    model::setUiMode,
                    model::setColorMode,
                    model::setKeyColor,
                    model::setFloatingBottomBar,
                    setLanguage,
                ),
            )
        SettingsPage.Accounts ->
            AccountsScreen(
                AccountsUiState(
                    accounts = state.accounts,
                    available = socket,
                    busy = state.busy,
                    controlUrl = state.preferences?.controlUrl,
                    busyAction = state.busyAction,
                    pendingLogin = state.pendingLogin,
                    previousAccountName = state.previousAccountName,
                ),
                AccountsActions(
                    back,
                    model::accounts,
                    model::changeAccount,
                    model::addAccount,
                    model::logout,
                    openAuth = context::openWeb,
                    cancelLogin = model::cancelPendingLogin,
                ),
            )
        SettingsPage.CoreSettings ->
            CoreSettingsScreen(
                CoreSettingsUiState(state),
                CoreSettingsActions(
                    back = back,
                    setAutoStart = { model.setConfig(ConfigKey.AUTO_START, it.toString()) },
                    options = model::setOptions,
                    applyChanges = model::applyCoreSettings,
                    restart = model::restartDaemon,
                ),
                active = active,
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
        SettingsPage.SplitTunnel ->
            SplitTunnelScreen(
                SplitTunnelUiState(state),
                SplitTunnelActions(back, model::setSplitTunnelMode, model::setSplitTunnelPackage, refresh = {
                    model.loadInstalledApps(refresh = true)
                }),
            )
        SettingsPage.Subnets -> SubnetsScreen(SubnetsUiState(state.preferences, state.busy), SubnetsActions(back, model::setOptions))
        SettingsPage.Netcheck -> NetcheckScreen(NetcheckUiState(state.netcheck, state.busy, socket), NetcheckActions(back, model::netcheck))
        SettingsPage.Runtime ->
            RuntimeScreen(
                RuntimeUiState(state),
                RuntimeActions(
                    back = back,
                    restart = model::restartDaemon,
                    check = model::doctor,
                    refresh = model::refresh,
                    install = model::installModule,
                    reboot = model::rebootDevice,
                    openNotificationSettings = context::openNotificationSettings,
                ),
            )
        SettingsPage.NetworkAccess ->
            NetworkAccessScreen(
                NetworkAccessUiState(state),
                NetworkAccessActions(back, model::setOptions),
            )
        SettingsPage.Logs ->
            LogsScreen(
                LogsUiState(state.logs, state.busy, module),
                LogsActions(
                    back,
                    model::logs,
                    context::copyText,
                    context::shareText,
                    copyLine = { number, line -> context.copyText(line, context.getString(R.string.log_line_label, number)) },
                ),
            )
        SettingsPage.About -> AboutScreen(AboutUiState(state), AboutActions(back) { push(Route.license(it)) })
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

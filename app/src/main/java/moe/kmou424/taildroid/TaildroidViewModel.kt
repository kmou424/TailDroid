package moe.kmou424.taildroid

import android.app.Application
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.kmou424.taildroid.core.Account
import moe.kmou424.taildroid.core.AuthLinkEvents
import moe.kmou424.taildroid.core.CommandFailure
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.CoreApplyResult
import moe.kmou424.taildroid.core.DEFAULT_TAILDROP_DIR
import moe.kmou424.taildroid.core.DoctorReport
import moe.kmou424.taildroid.core.LibsuRunner
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.core.ManagerUnavailable
import moe.kmou424.taildroid.core.ModuleProbe
import moe.kmou424.taildroid.core.ModuleSelfInstaller
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.Netcheck
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PeerPingController
import moe.kmou424.taildroid.core.PendingLoginState
import moe.kmou424.taildroid.core.PendingRebootStore
import moe.kmou424.taildroid.core.RootModuleSnapshot
import moe.kmou424.taildroid.core.RootUnavailable
import moe.kmou424.taildroid.core.SelfSystemInfo
import moe.kmou424.taildroid.core.TaildroidCtlClient
import moe.kmou424.taildroid.core.TailscaleClient
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.core.TailscaleStatusParser
import moe.kmou424.taildroid.core.TailscaleUser
import moe.kmou424.taildroid.core.discardPendingLogin
import moe.kmou424.taildroid.core.displayName
import moe.kmou424.taildroid.core.hasNotificationPermission
import moe.kmou424.taildroid.core.listAndroidPackages
import moe.kmou424.taildroid.core.readSelfSystemInfo
import moe.kmou424.taildroid.core.reconcilePendingLogin
import moe.kmou424.taildroid.core.resolveModuleHealth
import moe.kmou424.taildroid.core.restorableAccount
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.transfer.ReceivedFiles
import moe.kmou424.taildroid.transfer.TaildropTransferService
import moe.kmou424.taildroid.ui.screen.splittunnel.InstalledApp
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelMode
import moe.kmou424.taildroid.ui.screen.splittunnel.appProfileKind
import moe.kmou424.taildroid.ui.screen.splittunnel.canonicalSplitPackage
import moe.kmou424.taildroid.ui.screen.splittunnel.formatSplitPackages
import moe.kmou424.taildroid.ui.screen.splittunnel.parseSplitPackages
import moe.kmou424.taildroid.ui.screen.splittunnel.splitPackagePattern
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.ThemeSettingsStore
import moe.kmou424.taildroid.ui.theme.UiMode

enum class ModuleHealth { Loading, Ready, Missing, Outdated, Newer, PendingReboot, Disabled, PendingRemoval, RootDenied, Error }

enum class BusyAction { SignIn, Power, AddAccount, AccountMutation, Other }

data class RuntimeState(
    val health: ModuleHealth = ModuleHealth.Loading,
    val module: ModuleStatus? = null,
    val tailscale: TailscaleStatus? = null,
    val installable: Boolean = false,
    val busyAction: BusyAction? = null,
    val busy: Boolean = busyAction != null,
    val refreshing: Boolean = false,
    val preferences: TailscalePreferences? = null,
    val netcheck: Netcheck? = null,
    val accounts: List<Account>? = null,
    val logs: Map<LogSource, String> = emptyMap(),
    val doctor: DoctorReport? = null,
    val received: List<ReceivedFile> = emptyList(),
    val installedApps: List<InstalledApp>? = null,
    val refreshingApps: Boolean = false,
    val coreRestartRequired: Boolean = false,
    val pendingLogin: PendingLoginState? = null,
    val moduleProbe: RootModuleSnapshot? = null,
    val notificationsEnabled: Boolean = true,
    val selfSystemInfo: SelfSystemInfo = SelfSystemInfo("", 0, "", ""),
) {
    val previousAccountName: String?
        get() {
            val previousId =
                when (val pending = pendingLogin) {
                    is PendingLoginState.StartingAttempt -> pending.previousAccountId
                    is PendingLoginState.PendingNew -> pending.previousAccountId
                    is PendingLoginState.PendingReauth -> null
                    null -> return null
                }
            return restorableAccount(accounts.orEmpty(), previousId)?.displayName
        }

    val peers: List<Peer>
        get() =
            tailscale?.peers.orEmpty().sortedWith(
                compareByDescending<Peer> { it.online }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
    val selfPeer: Peer? get() = tailscale?.self?.copy(isSelf = true)
    val users: Map<Long, TailscaleUser>
        get() =
            tailscale
                ?.userMap
                .orEmpty()
                .mapNotNull { (key, user) -> key.toLongOrNull()?.let { it to user } }
                .toMap()
    val tailscaleVersion: String get() = tailscale?.version.orEmpty()

    fun peerById(id: String): Peer? = selfPeer?.takeIf { it.id == id } ?: peers.firstOrNull { it.id == id }

    val taildropDir: String get() = module?.config?.taildropDir ?: DEFAULT_TAILDROP_DIR
    val autoReceiveSupported: Boolean get() = module?.config?.taildropAutoReceive != null
    val taildropAutoReceive: Boolean get() = module?.config?.taildropAutoReceive == ConfigSwitch.On
}

internal const val FOREGROUND_FAST_AUTH_TICKS = 20
private val foregroundStartupStates = setOf("Starting", "NoState")

internal val RuntimeState.awaitingAuth: Boolean
    get() = tailscale?.backendState == "NeedsLogin" || tailscale?.backendState == "NeedsMachineAuth"

internal fun foregroundRefreshIntervalMs(
    state: RuntimeState,
    fastTicks: Int,
): Long =
    when {
        state.module?.daemonRunning == true &&
            (!state.module.socketReady || state.tailscale == null || state.tailscale.backendState in foregroundStartupStates) -> 1_500L
        state.module?.daemonRunning == true && state.awaitingAuth -> if (fastTicks < FOREGROUND_FAST_AUTH_TICKS) 1_500L else 5_000L
        state.tailscale?.backendState == "Running" -> 10_000L
        else -> 15_000L
    }

internal fun signInFlags(
    status: TailscaleStatus?,
    preferences: TailscalePreferences?,
): List<String> =
    buildList {
        if (status?.backendState != "NeedsLogin") return@buildList
        if (status.haveNodeKey && status.authUrl.isBlank()) add("--force-reauth")
        if (preferences == null) return@buildList
        if (!preferences.acceptDns) add("--accept-dns=false")
        if (preferences.acceptRoutes) add("--accept-routes=true")
        if (preferences.ssh) add("--ssh=true")
        if (preferences.shieldsUp) add("--shields-up=true")
        if (preferences.allowLanAccess) add("--exit-node-allow-lan-access=true")
        if (!preferences.advertiseRoutes.isNullOrEmpty()) add("--advertise-routes=${preferences.advertiseRoutes.joinToString(",")}")
        if (preferences.controlUrl.isNotBlank()) add("--login-server=${preferences.controlUrl}")
        val statusExitNode =
            status.exitNode
                ?.ips
                ?.firstOrNull()
                .orEmpty()
        val exitNode = preferences.autoExitNode.ifBlank { preferences.exitNodeIp.ifBlank { statusExitNode } }
        if (exitNode.isNotBlank()) add("--exit-node=$exitNode")
    }

private fun TailscaleStatus?.snapshotIdentity() = Triple(this?.backendState, this?.self?.id, this?.tailnet?.name)

internal fun isInteractiveLoginTimeout(error: Throwable): Boolean =
    when (error) {
        is TimeoutCancellationException -> true
        is CommandFailure -> {
            val message = "timeout waiting for Tailscale service"
            error.result.output.contains(message, ignoreCase = true) || error.result.error.contains(message, ignoreCase = true)
        }
        else -> false
    }

class TaildroidViewModel(
    private val app: Application,
) : AndroidViewModel(app) {
    private val runner = LibsuRunner()
    private val ctl = TaildroidCtlClient(runner)
    private val tailscale = TailscaleClient(runner)
    private val installer = ModuleSelfInstaller(app, runner)
    private val moduleProbe = ModuleProbe(runner)
    private val pendingRebootStore = PendingRebootStore(app)
    private val receivedFiles = ReceivedFiles(app, runner)
    private val store = ThemeSettingsStore(app)
    private val mutex = Mutex()
    private val updates =
        MutableStateFlow(RuntimeState(notificationsEnabled = app.hasNotificationPermission(), selfSystemInfo = readSelfSystemInfo()))
    private val messages = Channel<String>(Channel.BUFFERED)
    private val authLinks = AuthLinkEvents()
    private var loginJob: Job? = null
    private var cancelLoginJob: Job? = null
    private var loginAttempt: PendingLoginState.StartingAttempt? = null
    private var loginStarting = false
    private val pingStatusRequests = Channel<Unit>(Channel.CONFLATED)
    private val pingController =
        PeerPingController(
            viewModelScope,
            tailscale,
            { localString(R.string.command_failed) },
            onLivePingSyncNeeded = { pingStatusRequests.trySend(Unit) },
        )
    val runtime = updates.asStateFlow()
    val notices = messages.receiveAsFlow()
    val authUrls = authLinks.urls
    val appearance = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val peerLatencies = pingController.peerLatencies
    val probingPeers = pingController.probingPeers
    val livePing = pingController.livePing

    init {
        viewModelScope.launch {
            for (request in pingStatusRequests) {
                mutex.withLock {
                    val current = updates.value
                    if (current.module?.socketReady != true) return@withLock
                    val status = recover { tailscale.status() } ?: return@withLock
                    if (status.snapshotIdentity() == current.tailscale.snapshotIdentity()) {
                        publishSnapshot(updates.value.copy(tailscale = status))
                    } else {
                        refreshSnapshot()
                    }
                }
            }
        }
    }

    fun setUiMode(mode: UiMode) = action { store.setUiMode(mode) }

    fun setColorMode(mode: ColorMode) = action { store.setColorMode(mode) }

    fun setKeyColor(seed: Int) = action { store.setKeyColor(seed) }

    fun setFloatingBottomBar(floating: Boolean) = action { store.setFloatingBottomBar(floating) }

    fun syncNotificationPermission(enabled: Boolean) {
        updates.update { it.copy(notificationsEnabled = enabled) }
    }

    fun refresh() {
        viewModelScope.launch {
            updates.update { it.copy(refreshing = true) }
            try {
                mutex.withLock {
                    refreshSnapshot()
                    if (updates.value.module != null) recover { loadReceivedFiles() }
                }
            } finally {
                updates.update { it.copy(refreshing = false) }
            }
        }
    }

    suspend fun refreshSilently() {
        if (!mutex.tryLock()) return
        try {
            refreshSnapshot()
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun refreshSnapshot(forceAccountSnapshot: Boolean = false) {
        val previous = updates.value
        val previousIdentity = previous.tailscale.snapshotIdentity()
        val installable = recover { installer.available() } ?: false
        var module: ModuleStatus? = null
        var snapshot: RootModuleSnapshot? = null
        val health =
            try {
                snapshot = moduleProbe.probe()
                val shouldReadCtl = snapshot.ctlExecutable && !snapshot.disabled
                if (shouldReadCtl) module = recover { ctl.status() }
                val liveCode = module?.moduleVersionCode?.takeIf { it > 0 } ?: snapshot.liveVersionCode?.takeIf { it > 0 }
                val stagedCode = snapshot.stagedVersionCode?.takeIf { it > 0 }
                val expected = BuildConfig.MODULE_VERSION_CODE
                if (liveCode == expected && !snapshot.updateFlag && stagedCode == null) {
                    pendingRebootStore.clear()
                }
                resolveModuleHealth(
                    snapshot,
                    module,
                    shouldReadCtl && module == null,
                    expected,
                    pendingRebootStore.isPendingReboot(expected),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RootUnavailable) {
                ModuleHealth.RootDenied
            } catch (_: Exception) {
                ModuleHealth.Error
            }
        val socketReady = module?.socketReady == true
        val status = if (socketReady) recover { tailscale.status() } else null
        val identityChanged = socketReady && previousIdentity != status.snapshotIdentity()
        val pidChanged = previous.module?.daemonPid != module?.daemonPid
        val refreshProfile = identityChanged || pidChanged || forceAccountSnapshot
        val accounts =
            when {
                !socketReady -> null
                refreshProfile || previous.accounts == null || status?.backendState in setOf("NeedsLogin", "Running") ->
                    recover { tailscale.listAccounts() }
                else -> previous.accounts
            }
        val accountChanged = previous.accounts?.firstOrNull(Account::active)?.id != accounts?.firstOrNull(Account::active)?.id
        val preferences =
            when {
                !socketReady -> null
                refreshProfile || accountChanged || previous.preferences == null -> recover { tailscale.preferences() }
                else -> previous.preferences
            }
        publishSnapshot(
            updates.value.copy(
                health = health,
                module = module,
                moduleProbe = snapshot,
                tailscale = status,
                installable = installable,
                preferences = preferences,
                accounts = accounts,
            ),
        )
    }

    private fun publishSnapshot(next: RuntimeState) {
        val previous = updates.value
        val running = next.tailscale?.backendState == "Running"
        val wasRunning = previous.tailscale?.backendState == "Running"
        val pidChanged = previous.module?.daemonPid != next.module?.daemonPid
        val accountChanged = previous.accounts?.firstOrNull(Account::active)?.id != next.accounts?.firstOrNull(Account::active)?.id
        val connectionChanged = wasRunning && previous.tailscale.snapshotIdentity() != next.tailscale.snapshotIdentity()
        if (pidChanged || accountChanged || connectionChanged) {
            pingController.invalidate()
        }
        if (!loginStarting && next.tailscale?.backendState in setOf("Running", "Stopped", "NeedsMachineAuth")) loginAttempt = null
        updates.value =
            next.copy(
                pendingLogin =
                    reconcilePendingLogin(
                        next.tailscale,
                        next.accounts,
                        loginAttempt,
                        loginStarting,
                        next.preferences?.controlUrl.orEmpty(),
                    ),
            )
        pingController.updatePeers(if (running) next.peers else emptyList())
    }

    fun power() =
        action(BusyAction.Power, refresh = true) {
            val module = updates.value.module ?: return@action
            if (!module.daemonRunning) {
                ctl.startDaemon()
            } else if (module.socketReady) {
                when (updates.value.tailscale?.backendState) {
                    "Running", "Starting" -> {
                        pingController.invalidate()
                        tailscale.down()
                    }
                    else -> tailscale.up()
                }
            }
        }

    fun restartDaemon() =
        action(refresh = true) {
            ctl.restartDaemon()
            updates.update { it.copy(coreRestartRequired = false) }
        }

    fun signIn() {
        if (loginJob?.isActive == true || cancelLoginJob?.isActive == true) return
        val status = updates.value.tailscale
        val url =
            status
                ?.takeUnless { it.backendState == "NeedsMachineAuth" }
                ?.authUrl
                ?.trim()
                ?.takeIf(TailscaleStatusParser::isValidWebUrl)
        if (url != null) {
            authLinks.send(authLinks.attemptId, url)
        } else {
            startLogin(BusyAction.SignIn) { id ->
                val current = updates.value.tailscale
                if (current?.backendState == "NeedsMachineAuth") {
                    TailscaleStatusParser.extractAuthUrl(tailscale.upForApproval())?.let { authLinks.send(id, it) }
                } else {
                    val prefs = updates.value.preferences ?: recover { tailscale.preferences() }
                    beginLoginAttempt(loginAttempt?.previousAccountId, prefs?.controlUrl.orEmpty(), updates.value.accounts)
                    publishAuthUrl(id, tailscale.up(signInFlags(current, prefs)))
                }
            }
        }
    }

    fun installModule() =
        action(refresh = true) {
            refreshSnapshot()
            if (updates.value.health !in setOf(ModuleHealth.Missing, ModuleHealth.Outdated)) return@action
            installer.install(
                updates.value.module,
                allowStagedReplace =
                    updates.value.moduleProbe
                        ?.stagedVersionCode
                        ?.let { it < BuildConfig.MODULE_VERSION_CODE } == true,
            )
            pendingRebootStore.markPendingReboot(BuildConfig.MODULE_VERSION_CODE)
            messages.trySend(localString(R.string.install_queued))
        }

    fun rebootDevice() =
        action {
            refreshSnapshot()
            if (updates.value.health !in setOf(ModuleHealth.PendingReboot, ModuleHealth.PendingRemoval)) return@action
            val result = runner.execute("/system/bin/svc power reboot || /system/bin/reboot")
            if (result.code != 0) throw CommandFailure(result)
        }

    fun setConfig(
        key: ConfigKey,
        value: String,
    ) = action(refresh = true) {
        ctl.setConfig(key, value)
        if (key == ConfigKey.TAILDROP_DIR) updates.update { it.copy(received = emptyList()) }
    }

    internal fun applyCoreSettings(
        changes: Map<ConfigKey, String>,
        onFinished: (CoreApplyResult) -> Unit,
    ) = action {
        var result = CoreApplyResult.Failed
        try {
            val module = updates.value.module ?: return@action
            result = ctl.applyCoreSettings(module, changes)
            if (module.daemonRunning && changes.isNotEmpty()) {
                updates.update { it.copy(coreRestartRequired = result == CoreApplyResult.RestartRequired) }
            }
            refreshSnapshot()
        } finally {
            onFinished(result)
        }
    }

    private var installedAppsFromRoot = false

    fun loadInstalledApps(refresh: Boolean = false) {
        viewModelScope.launch {
            val state = updates.value
            val retryWithRoot = !installedAppsFromRoot && state.health != ModuleHealth.RootDenied && state.module != null
            if (state.refreshingApps || (!refresh && !retryWithRoot && state.installedApps != null)) return@launch
            updates.update { it.copy(refreshingApps = true) }
            try {
                val apps = recover { withTimeout(15_000) { withContext(Dispatchers.IO) { installedApps() } } }
                if (apps != null) updates.update { it.copy(installedApps = apps) }
            } finally {
                updates.update { it.copy(refreshingApps = false) }
            }
        }
    }

    private suspend fun installedApps(): List<InstalledApp> {
        val pm = AppLanguage.wrap(app).packageManager

        @Suppress("DEPRECATION")
        val primary =
            pm.getInstalledApplications(0).filter { splitPackagePattern.matches(it.packageName) }.associate { info ->
                info.packageName to
                    InstalledApp(
                        info.packageName,
                        info.loadLabel(pm).toString().ifBlank { info.packageName },
                        info.uid,
                        info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                    )
            }
        val packagesByUser = recover { runner.listAndroidPackages() }
        if (packagesByUser.isNullOrEmpty()) {
            installedAppsFromRoot = false
            return primary.values.toList()
        }
        installedAppsFromRoot = true
        return packagesByUser
            .flatMap { (user, packages) ->
                val profile = appProfileKind(user.id, user.name)
                packages.filter { splitPackagePattern.matches(it.packageName) }.map { (packageName, uid) ->
                    val metadata = primary[packageName]
                    InstalledApp(packageName, metadata?.label ?: packageName, uid, metadata?.isSystem ?: false, user.id, profile)
                }
            }.distinctBy { it.storageKey }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) =
        action(refresh = true) {
            val config = splitTunnelConfig() ?: return@action
            if (mode == SplitTunnelMode.fromConfig(config.appSplitMode)) return@action
            if (mode != SplitTunnelMode.Off) {
                ctl.setConfig(ConfigKey.APP_SPLIT_PACKAGES, formatSplitPackages(parseSplitPackages(config.appSplitPackages)))
            }
            ctl.setConfig(ConfigKey.APP_SPLIT_MODE, mode.value)
        }

    fun setSplitTunnelPackage(
        storageKey: String,
        selected: Boolean,
    ) = action(refresh = true) {
        val config = splitTunnelConfig() ?: return@action
        if (SplitTunnelMode.fromConfig(config.appSplitMode) == SplitTunnelMode.Off) return@action
        val packageKey = requireNotNull(canonicalSplitPackage(storageKey))
        val packages = parseSplitPackages(config.appSplitPackages)
        val next = if (selected) packages + packageKey else packages - packageKey
        if (next != packages) ctl.setConfig(ConfigKey.APP_SPLIT_PACKAGES, formatSplitPackages(next))
    }

    private fun splitTunnelConfig() =
        updates.value.module
            ?.takeIf { it.capabilities?.uidSplitTunnel == true }
            ?.config

    fun fetchPreferences() = action { loadPreferences() }

    private suspend fun loadPreferences() {
        updates.update { it.copy(preferences = tailscale.preferences()) }
    }

    fun setOptions(options: TailscaleOptions) =
        action(refresh = true) {
            tailscale.setOptions(options)
            loadPreferences()
        }

    fun netcheck() =
        action {
            val report = tailscale.netcheck()
            updates.update { it.copy(netcheck = report) }
        }

    fun doctor() =
        action {
            val report = ctl.doctor()
            updates.update { it.copy(doctor = report) }
        }

    fun logs(source: LogSource) =
        action {
            val output = ctl.readLogs(source, 300)
            updates.update { it.copy(logs = it.logs + (source to output)) }
        }

    fun startLivePing(peer: Peer) = pingController.startLivePing(peer)

    fun stopLivePing() = pingController.stopLivePing()

    fun closeLivePing(peerId: String? = null) = pingController.closeLivePing(peerId)

    fun syncVisiblePeersForProbing(visiblePeerIds: List<String>) = pingController.syncVisiblePeersForProbing(visiblePeerIds)

    fun stopPeerListProbing() = pingController.stopPeerListProbing()

    fun accounts() = action { refreshSnapshot(forceAccountSnapshot = true) }

    fun changeAccount(id: String) {
        authLinks.advance()
        action(BusyAction.AccountMutation) {
            pingController.invalidate()
            try {
                val result = tailscale.switchAccountAllowStopped(id)
                val accounts = tailscale.listAccounts()
                if (accounts.none { it.id == id && it.active }) throw CommandFailure(result)
                loginAttempt = null
            } finally {
                refreshSnapshot(forceAccountSnapshot = true)
            }
        }
    }

    fun logout() {
        authLinks.advance()
        action(BusyAction.AccountMutation) {
            pingController.invalidate()
            try {
                tailscale.logout()
                loginAttempt = null
            } finally {
                refreshSnapshot(forceAccountSnapshot = true)
            }
        }
    }

    fun addAccount(server: String = "") =
        startLogin(BusyAction.AddAccount) { id ->
            val flags =
                server
                    .takeIf(String::isNotBlank)
                    ?.let {
                        require(TailscaleStatusParser.isValidWebUrl(it))
                        listOf("--login-server=$it")
                    }.orEmpty()
            val accounts = tailscale.listAccounts()
            val previous =
                accounts.firstOrNull(Account::active)?.id
                    ?: loginAttempt?.previousAccountId?.takeIf { id -> accounts.any { it.id == id } }
            beginLoginAttempt(previous, server, accounts)
            pingController.invalidate()
            publishAuthUrl(id, tailscale.login(flags))
        }

    private fun beginLoginAttempt(
        previousAccountId: String?,
        controlUrl: String,
        accounts: List<Account>?,
    ) {
        loginAttempt = PendingLoginState.StartingAttempt(previousAccountId, controlUrl)
        loginStarting = true
        publishSnapshot(updates.value.copy(accounts = accounts))
    }

    private fun startLogin(
        busyAction: BusyAction,
        block: suspend (Long) -> Unit,
    ) {
        if (loginJob?.isActive == true || cancelLoginJob?.isActive == true) return
        val id = authLinks.advance()
        loginJob =
            viewModelScope.launch {
                serializedAction(busyAction) {
                    try {
                        interactiveLogin(id) { block(id) }
                    } finally {
                        loginStarting = false
                        if (id == authLinks.attemptId) refreshSnapshot(forceAccountSnapshot = true)
                    }
                }
            }
    }

    fun cancelPendingLogin() {
        if (cancelLoginJob?.isActive == true) return
        val state = updates.value
        if (state.tailscale?.backendState == "NeedsMachineAuth" && state.pendingLogin == null) return
        val interrupted = loginJob
        val previousId = loginAttempt?.previousAccountId
        authLinks.advance()
        interrupted?.cancel()
        if (state.pendingLogin == null) return
        cancelLoginJob =
            viewModelScope.launch {
                interrupted?.join()
                serializedAction(BusyAction.AccountMutation) {
                    try {
                        val result = tailscale.discardPendingLogin(previousId)
                        loginAttempt = null
                        loginStarting = false
                        publishSnapshot(
                            updates.value.copy(tailscale = result.status, accounts = result.accounts, preferences = result.preferences),
                        )
                        if (result.cancelled) {
                            val name = result.restored?.displayName
                            val notice =
                                if (name == null) {
                                    localString(R.string.login_cancelled)
                                } else {
                                    localString(R.string.login_cancelled_restored, name)
                                }
                            messages.trySend(notice)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        refreshSnapshot(forceAccountSnapshot = true)
                        throw failure
                    }
                }
            }
    }

    private suspend fun interactiveLogin(
        id: Long,
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (error: Exception) {
            if (!isInteractiveLoginTimeout(error)) throw error
            val latest = recover { tailscale.status() }
            if (latest?.backendState == "Running") return
            val url =
                latest
                    ?.takeUnless { it.backendState == "NeedsMachineAuth" }
                    ?.authUrl
                    ?.takeIf(TailscaleStatusParser::isValidWebUrl)
            if (url != null) {
                authLinks.send(id, url)
            } else {
                messages.trySend(localString(R.string.login_timeout))
            }
        }
    }

    private suspend fun publishAuthUrl(
        id: Long,
        output: String,
    ) {
        val url =
            TailscaleStatusParser.extractAuthUrl(output)
                ?: recover { tailscale.status() }?.authUrl?.trim()?.takeIf(TailscaleStatusParser::isValidWebUrl)
        if (url != null) authLinks.send(id, url)
    }

    fun receiveOnce() = action { receiveFiles() }

    fun setTaildropAutoReceive(enabled: Boolean) = setConfig(ConfigKey.TAILDROP_AUTO_RECEIVE, enabled.toString())

    suspend fun refreshRecentFiles() {
        mutex.withLock {
            if (updates.value.module != null) recover { loadReceivedFiles() }
        }
    }

    private suspend fun receiveFiles() {
        try {
            ctl.receiveTaildropOnce()
        } finally {
            loadReceivedFiles()
        }
    }

    private suspend fun loadReceivedFiles() {
        val files = receivedFiles.list(updates.value.taildropDir)
        updates.update { it.copy(received = files) }
    }

    fun send(
        files: List<Uri>,
        target: String,
    ) {
        runCatching { TaildropTransferService.enqueue(app, files, target) }
            .onFailure { messages.trySend(localString(R.string.transfer_failed)) }
    }

    fun sendToPickedPeer(
        files: List<Uri>,
        peerId: String,
    ) {
        viewModelScope.launch {
            val target = recover { tailscale.status() }?.taildropTargets?.firstOrNull { it.id == peerId }?.target
            if (target == null) messages.trySend(localString(R.string.taildrop_target_unavailable)) else send(files, target)
        }
    }

    fun locate(file: ReceivedFile) = receivedFiles.locate(file)

    fun deleteReceived(file: ReceivedFile) =
        action(refresh = false) {
            try {
                if (!receivedFiles.delete(file)) messages.trySend(localString(R.string.taildrop_delete_failed))
            } finally {
                loadReceivedFiles()
            }
        }

    fun open(
        file: ReceivedFile,
        share: Boolean,
    ) = action {
        val intent = receivedFiles.intent(file, share)
        app.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun asset(name: String): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.assets
                .open(name)
                .bufferedReader()
                .use { it.readText() }
        }

    private fun action(
        busyAction: BusyAction = BusyAction.Other,
        refresh: Boolean = false,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            serializedAction(busyAction) {
                try {
                    block()
                } finally {
                    if (refresh) refreshSnapshot()
                }
            }
        }
    }

    private suspend fun serializedAction(
        busyAction: BusyAction,
        block: suspend () -> Unit,
    ) = mutex.withLock {
        updates.update { it.copy(busy = true, busyAction = busyAction) }
        try {
            withCommandFeedback(block)
        } finally {
            updates.update { it.copy(busy = false, busyAction = null) }
        }
    }

    private suspend fun withCommandFeedback(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: TimeoutCancellationException) {
            messages.trySend(localString(R.string.command_failed))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val text =
                when (failure) {
                    is RootUnavailable -> localString(R.string.root_denied)
                    is ManagerUnavailable -> localString(R.string.manager_unavailable)
                    is IllegalArgumentException -> localString(R.string.invalid_value)
                    is CommandFailure -> failure.result.error.ifBlank { localString(R.string.command_failed) }
                    else -> localString(R.string.command_failed)
                }
            messages.trySend(text)
        }
    }

    private fun localString(
        @StringRes id: Int,
        vararg args: Any,
    ) = AppLanguage.wrap(app).getString(id, *args)

    private suspend fun <T> recover(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}

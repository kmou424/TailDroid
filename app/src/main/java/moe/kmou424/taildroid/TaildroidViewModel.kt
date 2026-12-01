package moe.kmou424.taildroid

import android.app.Application
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import moe.kmou424.taildroid.core.CommandFailure
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.CoreApplyResult
import moe.kmou424.taildroid.core.DEFAULT_TAILDROP_DIR
import moe.kmou424.taildroid.core.DoctorReport
import moe.kmou424.taildroid.core.LibsuRunner
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.core.ManagerUnavailable
import moe.kmou424.taildroid.core.ModuleSelfInstaller
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.Netcheck
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.RootUnavailable
import moe.kmou424.taildroid.core.TaildroidCtlClient
import moe.kmou424.taildroid.core.TailscaleClient
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.core.TailscaleStatusParser
import moe.kmou424.taildroid.core.listAndroidPackages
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

enum class ModuleHealth { Loading, Ready, Missing, Mismatch, RootDenied, Error }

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
    val ping: Map<String, String> = emptyMap(),
    val received: List<ReceivedFile> = emptyList(),
    val installedApps: List<InstalledApp>? = null,
    val refreshingApps: Boolean = false,
    val coreRestartRequired: Boolean = false,
) {
    val peers: List<Peer>
        get() =
            tailscale?.peers.orEmpty().sortedWith(
                compareByDescending<Peer> { it.online }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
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
    private val receivedFiles = ReceivedFiles(app, runner)
    private val store = ThemeSettingsStore(app)
    private val mutex = Mutex()
    private val updates = MutableStateFlow(RuntimeState())
    private val messages = Channel<String>(Channel.BUFFERED)
    private val authLinks = Channel<String>(Channel.BUFFERED)
    val runtime = updates.asStateFlow()
    val notices = messages.receiveAsFlow()
    val authUrls = authLinks.receiveAsFlow()
    val appearance = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setUiMode(mode: UiMode) = action { store.setUiMode(mode) }

    fun setColorMode(mode: ColorMode) = action { store.setColorMode(mode) }

    fun setKeyColor(seed: Int) = action { store.setKeyColor(seed) }

    fun setFloatingBottomBar(floating: Boolean) = action { store.setFloatingBottomBar(floating) }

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

    private suspend fun refreshSnapshot() {
        val previous = updates.value
        val previousIdentity = previous.tailscale.snapshotIdentity()
        val installable = recover { installer.available() } ?: false
        var module: ModuleStatus? = null
        val health =
            try {
                if (!ctl.installed()) {
                    ModuleHealth.Missing
                } else {
                    module = ctl.status()
                    if (module.moduleVersionCode == BuildConfig.VERSION_CODE) ModuleHealth.Ready else ModuleHealth.Mismatch
                }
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
        val preferences =
            when {
                !socketReady -> null
                identityChanged -> recover { tailscale.preferences() }
                else -> previous.preferences
            }
        val accounts =
            if (identityChanged && previous.accounts != null) {
                recover { tailscale.listAccounts() }
            } else {
                previous.accounts
            }
        updates.update {
            it.copy(
                health = health,
                module = module,
                tailscale = status,
                installable = installable,
                preferences = preferences,
                accounts = accounts,
            )
        }
    }

    fun power() =
        action(BusyAction.Power, refresh = true) {
            val module = updates.value.module ?: return@action
            if (!module.daemonRunning) {
                ctl.startDaemon()
            } else if (module.socketReady) {
                when (updates.value.tailscale?.backendState) {
                    "Running", "Starting" -> tailscale.down()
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
        val status = updates.value.tailscale
        val url = status?.authUrl?.takeUnless { status.backendState == "NeedsMachineAuth" }
        if (!url.isNullOrBlank()) {
            authLinks.trySend(url)
        } else {
            action(BusyAction.SignIn, refresh = true) {
                interactiveLogin {
                    val current = updates.value.tailscale
                    if (current?.backendState == "NeedsMachineAuth") {
                        TailscaleStatusParser.extractAuthUrl(tailscale.upForApproval())?.let { authLinks.trySend(it) }
                    } else {
                        val prefs = updates.value.preferences ?: recover { tailscale.preferences() }
                        publishAuthUrl(tailscale.up(signInFlags(current, prefs)))
                    }
                }
            }
        }
    }

    fun installModule() =
        action(refresh = true) {
            check(updates.value.health in setOf(ModuleHealth.Mismatch, ModuleHealth.Missing))
            installer.install(updates.value.module)
            messages.trySend(localString(R.string.install_queued))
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

    fun ping(peer: Peer) =
        action {
            val target = peer.target ?: return@action
            val result = tailscale.ping(target)
            updates.update { it.copy(ping = it.ping + (peer.id to result)) }
        }

    fun accounts() = action { loadAccounts() }

    fun changeAccount(id: String) =
        action(BusyAction.AccountMutation, refresh = true) {
            tailscale.switchAccount(id)
            loadAccounts()
            loadPreferences()
        }

    fun logout() =
        action(BusyAction.AccountMutation, refresh = true) {
            tailscale.logout()
            loadAccounts()
        }

    fun addAccount(server: String = "") =
        action(BusyAction.AddAccount, refresh = true) {
            val flags =
                server
                    .takeIf(String::isNotBlank)
                    ?.let {
                        require(TailscaleStatusParser.isValidWebUrl(it))
                        listOf("--login-server=$it")
                    }.orEmpty()
            interactiveLogin {
                publishAuthUrl(tailscale.login(flags))
                recover { loadPreferences() }
            }
        }

    private suspend fun interactiveLogin(block: suspend () -> Unit) {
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
                authLinks.trySend(url)
            } else {
                messages.trySend(localString(R.string.login_timeout))
            }
        }
    }

    private suspend fun publishAuthUrl(output: String) {
        val url = TailscaleStatusParser.extractAuthUrl(output) ?: recover { tailscale.status() }?.authUrl
        if (!url.isNullOrBlank()) authLinks.trySend(url)
    }

    private suspend fun loadAccounts() {
        val list = tailscale.listAccounts()
        updates.update { it.copy(accounts = list) }
    }

    fun receiveOnce() = action { receiveFiles() }

    fun setTaildropAutoReceive(enabled: Boolean) = setConfig(ConfigKey.TAILDROP_AUTO_RECEIVE, enabled.toString())

    fun recentFiles() =
        action {
            if (updates.value.module != null) {
                loadReceivedFiles()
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
            mutex.withLock {
                updates.update { it.copy(busy = true, busyAction = busyAction) }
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
                } finally {
                    try {
                        if (refresh) refreshSnapshot()
                    } finally {
                        updates.update { it.copy(busy = false, busyAction = null) }
                    }
                }
            }
        }
    }

    private fun localString(
        @StringRes id: Int,
    ) = AppLanguage.wrap(app).getString(id)

    private suspend fun <T> recover(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}

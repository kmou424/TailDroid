package moe.kmou424.taildroid.ui.screen.runtime

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.UiMode

data class RuntimeUiState(
    val runtime: RuntimeState,
    val expanded: Boolean = false,
    val confirmInstall: Boolean = false,
    val draft: RuntimeDraft = RuntimeDraft(),
    val dialog: RuntimeDialog? = null,
) {
    private val config get() = runtime.module?.config
    val draftTunMode get() = draft.tunMode ?: config?.tunMode
    val draftProxyListen get() = draft.proxyListen ?: config?.proxyListen.orEmpty()
    val draftDnsListen get() = draft.dnsListen ?: config?.dnsListen.orEmpty()
    val pendingChanges get() = pendingRuntimeChanges(config, draft)
    val hasUnsavedChanges get() = pendingChanges.isNotEmpty()
    val running get() = runtime.module?.daemonRunning == true
    val socket get() = runtime.module?.socketReady == true
    val available get() = runtime.module != null
    val version get() = runtime.module?.tailscaleVersion?.takeIf(String::isNotBlank)
    val pid get() = runtime.module?.daemonPid
    val daemonLabel get() =
        if (running) {
            R.string.daemon_running
        } else if (available) {
            R.string.stopped
        } else {
            R.string.unknown
        }
    val daemonTone get() = if (running) StatusTone.POSITIVE else StatusTone.NEUTRAL
    internal val heroKind get() = if (running) HeroKind.Running else HeroKind.Offline
    internal val daemonTitle get() =
        if (running) {
            R.string.daemon_is_running
        } else if (available) {
            R.string.daemon_down
        } else {
            R.string.daemon
        }
    internal val canInstallModule get() = runtime.installable && runtime.health in setOf(ModuleHealth.Missing, ModuleHealth.Mismatch)
    internal val installLabel get() = if (runtime.health == ModuleHealth.Mismatch) R.string.update_module else R.string.install_module
    internal val canManageDaemon get() = available && !runtime.busy && !runtime.refreshing
    internal val saveLabel get() = if (running) R.string.save_and_restart else R.string.save
    internal val saveGuidance get() = if (running) R.string.runtime_save_restart_hint else R.string.runtime_save_hint
    internal val listenAddress get() = if (dialog == RuntimeDialog.Proxy) draftProxyListen else draftDnsListen
    internal val magicDnsSuffix: String?
        get() {
            val status = runtime.tailscale ?: return null
            val tailnetSuffix = status.tailnet?.magicDnsSuffix
            return status.magicDnsSuffix?.takeIf(String::isNotBlank) ?: tailnetSuffix?.takeIf(String::isNotBlank)
        }

    internal fun listenError(address: String): Int? {
        if (!isValidLoopbackListen(address)) return R.string.proxy_invalid_listen
        val other = if (dialog == RuntimeDialog.Proxy) draftDnsListen else draftProxyListen
        val endpoint = loopbackEndpoint(address)
        return R.string.proxy_duplicate_listen.takeIf { endpoint != null && endpoint == loopbackEndpoint(other) }
    }

    @Composable
    internal fun pendingSummary(): String {
        val labels = mutableListOf<String>()
        for (key in pendingChanges.keys) {
            labels += stringResource(runtimeSettingLabel(key))
        }
        return labels.joinToString("\n") { "• $it" } + "\n\n" + stringResource(saveGuidance)
    }

    internal val capabilityRows: List<CapabilityRow>
        get() {
            val caps = runtime.module?.capabilities
            val split =
                when {
                    caps == null -> R.string.unavailable
                    !caps.uidSplitTunnel -> R.string.unsupported
                    runtime.module.splitTunnelActive -> R.string.capability_active
                    else -> R.string.capability_ready
                }
            val offload = caps?.socketKeepaliveOffload
            return listOf(
                CapabilityRow(R.string.kernel_tun, text("/dev/net/tun"), readiness(caps?.kernelTun)),
                CapabilityRow(R.string.doctor_wireguard, text("CONFIG_WIREGUARD"), readiness(caps?.kernelWireGuard)),
                CapabilityRow(R.string.split_tunnel_uid, text("ip rule uidrange · pref 18000"), split),
                CapabilityRow(
                    R.string.capability_hot_reload,
                    text("/localapi/v0/taildroid"),
                    if (caps?.liveHotReload == true) R.string.capability_active else R.string.unavailable,
                ),
                CapabilityRow(
                    R.string.capability_ipv6,
                    text("2000::/3"),
                    if (caps?.ipv6Global == false) R.string.none else readiness(caps?.ipv6Global),
                ),
                CapabilityRow(
                    R.string.capability_keepalive,
                    offload?.let { text(R.string.capability_slots, it.wifiSlots, it.cellularSlots) },
                    readiness(offload?.let { it.wifiSlots > 0 || it.cellularSlots > 0 }),
                ),
            )
        }

    @Composable
    internal fun daemonSubtitle(): String {
        val socketLabel = stringResource(if (socket) R.string.socket_ready else R.string.socket_unavailable)
        return listOfNotNull(version, pid?.let { stringResource(R.string.daemon_pid, it) }, socketLabel).joinToString(" · ")
    }

    @Composable
    fun sessionTraffic(): String {
        val context = LocalContext.current
        val self = runtime.tailscale?.self ?: return stringResource(R.string.unavailable)
        return stringResource(
            R.string.traffic_summary,
            Formatter.formatShortFileSize(context, self.rxBytes),
            Formatter.formatShortFileSize(context, self.txBytes),
        )
    }

    fun behavior(actions: RuntimeActions): SettingSection =
        SettingSection(
            text(R.string.module_behavior),
            buildList {
                add(
                    SettingEntry.Toggle(text(R.string.auto_start), config?.autoStart == ConfigSwitch.On, available && !runtime.busy) {
                        actions.config(ConfigKey.AUTO_START, it.toString())
                    },
                )
                val tunMode = draftTunMode
                if (tunMode != null && available) {
                    add(
                        SettingEntry.Choice(
                            text(R.string.tun_mode),
                            listOf(text(R.string.kernel_tun), text(R.string.userspace)),
                            if (tunMode == "kernel") 0 else 1,
                        ) { actions.setDraftTun(if (it == 0) "kernel" else "userspace") },
                    )
                }
            },
        )

    fun proxies(actions: RuntimeActions): SettingSection =
        SettingSection(
            text(R.string.local_proxy_magic_dns),
            buildList {
                fun listenRow(
                    dialog: RuntimeDialog,
                    address: String,
                ) {
                    val title = text(runtimeSettingLabel(requireNotNull(dialog.listenKey)))
                    val detail = if (address.isEmpty()) text(R.string.proxy_off) else text(address)
                    add(SettingEntry.Link(title, detail) { actions.editListen(dialog) })
                }
                listenRow(RuntimeDialog.Proxy, draftProxyListen)
                listenRow(RuntimeDialog.Dns, draftDnsListen)
                if (draftProxyListen.isNotBlank() || draftDnsListen.isNotBlank()) {
                    add(
                        SettingEntry.Link(text(R.string.copy_mihomo_config), null) {
                            actions.copy(mihomoConfigSnippet(draftProxyListen, draftDnsListen, magicDnsSuffix))
                        },
                    )
                }
            },
        )

    fun environment(actions: RuntimeActions): SettingSection {
        val checks = runtime.doctor?.checks.orEmpty()
        return SettingSection(
            text(R.string.environment_readiness),
            buildList {
                val summary =
                    if (checks.isEmpty()) {
                        text(R.string.environment_readiness_hint)
                    } else {
                        text(R.string.environment_ready, checks.count { it.status == "pass" }, checks.size)
                    }
                add(SettingEntry.Link(text(R.string.environment_readiness), summary, actions.toggleEnvironment))
                if (expanded) {
                    checks.forEach { check ->
                        val (label, tone) =
                            when (check.status) {
                                "pass" -> R.string.pass to StatusTone.POSITIVE
                                "warn" -> R.string.warning to StatusTone.WARNING
                                "fail" -> R.string.fail to StatusTone.ERROR
                                else -> R.string.unknown to StatusTone.NEUTRAL
                            }
                        val title =
                            when (check.id) {
                                "root" -> R.string.doctor_root
                                "module" -> R.string.module_health
                                "binary" -> R.string.doctor_binary
                                "tun" -> R.string.kernel_tun
                                "iptables" -> R.string.doctor_routing
                                "socket" -> R.string.doctor_socket
                                "wireguard" -> R.string.doctor_wireguard
                                else -> null
                            }
                        add(SettingEntry.Badge(title?.let { text(it) } ?: text(check.title), text(check.detail), text(label), tone))
                    }
                }
            },
        )
    }

    internal fun retainInstallRequest(requestedHealth: ModuleHealth?): ModuleHealth? =
        requestedHealth?.takeIf { canInstallModule && it == runtime.health }

    internal fun installIfEligible(
        requestedHealth: ModuleHealth?,
        install: () -> Unit,
    ) {
        if (retainInstallRequest(requestedHealth) != null && !runtime.busy) install()
    }
}

data class RuntimeDraft(
    val tunMode: String? = null,
    val proxyListen: String? = null,
    val dnsListen: String? = null,
)

enum class RuntimeDialog(
    val listenKey: ConfigKey? = null,
    val placeholder: String = "",
) {
    Proxy(ConfigKey.PROXY_LISTEN, "127.0.0.1:1055"),
    Dns(ConfigKey.DNS_LISTEN, "127.0.0.1:1053"),
    Save,
    Unsaved,
}

internal fun runtimeSettingLabel(key: ConfigKey): Int =
    when (key) {
        ConfigKey.TUN_MODE -> R.string.tun_mode
        ConfigKey.PROXY_LISTEN -> R.string.mixed_proxy
        ConfigKey.DNS_LISTEN -> R.string.magic_dns_forwarder
        else -> error("Not a staged runtime setting: $key")
    }

internal fun pendingRuntimeChanges(
    saved: ModuleConfig?,
    draft: RuntimeDraft,
): Map<ConfigKey, String> =
    buildMap {
        draft.tunMode?.takeIf { it != saved?.tunMode }?.let { put(ConfigKey.TUN_MODE, it) }
        draft.proxyListen?.takeIf { it != saved?.proxyListen }?.let { put(ConfigKey.PROXY_LISTEN, it) }
        draft.dnsListen?.takeIf { it != saved?.dnsListen }?.let { put(ConfigKey.DNS_LISTEN, it) }
    }

private val loopbackListen = Regex("""(127\.0\.0\.1|\[::1]):([0-9]+)""")

private fun loopbackEndpoint(value: String): Pair<String, Int>? {
    val (host, portText) = loopbackListen.matchEntire(value)?.destructured ?: return null
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    return host.removeSurrounding("[", "]") to port
}

internal fun isValidLoopbackListen(value: String): Boolean = value.isEmpty() || loopbackEndpoint(value) != null

internal fun mihomoConfigSnippet(
    proxyListen: String,
    dnsListen: String,
    magicDnsSuffix: String? = null,
): String =
    buildString {
        val domain = magicDnsSuffix?.trim()?.trim('.').orEmpty()
        val suffix = domain.ifBlank { "ts.net" }
        val proxy = loopbackEndpoint(proxyListen)
        if (proxy != null) {
            val (host, port) = proxy
            appendLine("proxies:")
            appendLine("  - name: Tailscale")
            appendLine("    type: socks5")
            appendLine("    server: '$host'")
            appendLine("    port: $port")
            appendLine("    udp: true")
        }
        if (loopbackEndpoint(dnsListen) != null) {
            appendLine("dns:")
            appendLine("  enable: true")
            appendLine("  nameserver-policy:")
            appendLine("    '+.$suffix': ['$dnsListen']")
        }
        appendLine("rules:")
        appendLine("  - PROCESS-NAME,tailscaled,DIRECT")
        if (proxy != null) {
            appendLine("  - IP-CIDR,100.64.0.0/10,Tailscale,no-resolve")
            appendLine("  - IP-CIDR6,fd7a:115c:a1e0::/48,Tailscale,no-resolve")
            appendLine("  - DOMAIN-SUFFIX,$suffix,Tailscale")
        }
    }

internal data class CapabilityRow(
    val title: Int,
    val detail: UiText?,
    val status: Int,
) {
    val tone: StatusTone
        get() =
            when (status) {
                R.string.capability_active, R.string.capability_ready -> StatusTone.POSITIVE
                R.string.unsupported -> StatusTone.WARNING
                else -> StatusTone.NEUTRAL
            }
}

private fun readiness(ready: Boolean?) = if (ready == true) R.string.capability_ready else R.string.unavailable

data class RuntimeActions(
    val back: () -> Unit,
    val restart: () -> Unit,
    val config: (ConfigKey, String) -> Unit,
    val check: () -> Unit,
    val refresh: () -> Unit,
    val install: () -> Unit,
    val applyChanges: (changes: Map<ConfigKey, String>, restart: Boolean, onSuccess: () -> Unit) -> Unit,
    val copy: (String) -> Unit,
    val toggleEnvironment: () -> Unit = {},
    val askInstall: () -> Unit = {},
    val dismissInstall: () -> Unit = {},
    val setDraftTun: (String) -> Unit = {},
    val editListen: (RuntimeDialog) -> Unit = {},
    val stageListen: (String) -> Unit = {},
    val askSave: () -> Unit = {},
    val dismissDialog: () -> Unit = {},
    val discardAndBack: () -> Unit = {},
    val confirmSave: () -> Unit = {},
)

@Composable
fun RuntimeScreen(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pendingInstallHealth by rememberSaveable { mutableStateOf<ModuleHealth?>(null) }
    var draftTun by rememberSaveable { mutableStateOf<String?>(null) }
    var draftProxy by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDns by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf<RuntimeDialog?>(null) }
    val requestedHealth = pendingInstallHealth
    val validRequest = state.retainInstallRequest(requestedHealth)
    if (requestedHealth != validRequest) {
        SideEffect { if (pendingInstallHealth == requestedHealth) pendingInstallHealth = null }
    }
    val renderState =
        state.copy(
            expanded = expanded,
            confirmInstall = validRequest != null,
            draft = RuntimeDraft(draftTun, draftProxy, draftDns),
            dialog = dialog,
        )
    val pending = renderState.pendingChanges
    if (state.available) {
        // Drop overrides that have been written, so subsequent refreshes can update clean fields.
        SideEffect {
            if (draftTun == renderState.draft.tunMode) draftTun = pending[ConfigKey.TUN_MODE]
            if (draftProxy == renderState.draft.proxyListen) draftProxy = pending[ConfigKey.PROXY_LISTEN]
            if (draftDns == renderState.draft.dnsListen) draftDns = pending[ConfigKey.DNS_LISTEN]
        }
    }
    val goBack: () -> Unit = {
        if (!renderState.hasUnsavedChanges) {
            actions.back()
        } else if (!state.runtime.busy) {
            dialog = RuntimeDialog.Unsaved
        }
    }
    BackHandler(enabled = renderState.hasUnsavedChanges, onBack = goBack)
    val callbacks =
        actions.copy(
            back = goBack,
            setDraftTun = { draftTun = it },
            editListen = { dialog = it },
            stageListen = { address ->
                if (renderState.listenError(address) == null) {
                    when (dialog) {
                        RuntimeDialog.Proxy -> draftProxy = address
                        RuntimeDialog.Dns -> draftDns = address
                        else -> Unit
                    }
                    dialog = null
                }
            },
            askSave = { dialog = RuntimeDialog.Save },
            dismissDialog = { dialog = null },
            discardAndBack = {
                draftTun = null
                draftProxy = null
                draftDns = null
                dialog = null
                actions.back()
            },
            confirmSave = {
                if (renderState.canManageDaemon && pending.isNotEmpty()) {
                    val leaving = dialog == RuntimeDialog.Unsaved
                    dialog = null
                    val onSuccess = if (leaving) actions.back else ({})
                    actions.applyChanges(pending, renderState.running, onSuccess)
                }
            },
            toggleEnvironment = {
                expanded = !expanded
                if (expanded && state.available && state.runtime.doctor == null) actions.check()
            },
            check = {
                if (state.canManageDaemon) {
                    expanded = true
                    actions.check()
                }
            },
            refresh = {
                if (state.canManageDaemon) {
                    actions.check()
                } else if (!state.available && !state.runtime.busy && !state.runtime.refreshing) {
                    actions.refresh()
                }
            },
            askInstall = { if (state.canInstallModule && !state.runtime.busy) pendingInstallHealth = state.runtime.health },
            dismissInstall = { pendingInstallHealth = null },
            install = {
                val request = pendingInstallHealth
                pendingInstallHealth = null
                state.installIfEligible(request, actions.install)
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> RuntimeMiuix(renderState, callbacks)
        UiMode.Material -> RuntimeMaterial(renderState, callbacks)
    }
}

@Composable
internal fun RuntimeInstallDialog(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    if (state.confirmInstall) {
        val title = stringResource(state.installLabel)
        ConfirmDialog(title, stringResource(R.string.confirm_install), title, actions.dismissInstall, actions.install)
    }
}

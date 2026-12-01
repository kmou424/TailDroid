package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.ModuleHealthNotice
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.liveModuleVersionLabel
import moe.kmou424.taildroid.ui.moduleHealthNotice
import moe.kmou424.taildroid.ui.stagedModuleVersionLabel
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.UiMode
import moe.kmou424.taildroid.ui.trafficSummary

data class RuntimeUiState(
    val runtime: RuntimeState,
    val expanded: Boolean = false,
    val confirmInstall: Boolean = false,
    val confirmReboot: Boolean = false,
) {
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
    internal val canInstallModule get() = runtime.installable && runtime.health in setOf(ModuleHealth.Missing, ModuleHealth.Outdated)
    internal val installLabel get() = if (runtime.health == ModuleHealth.Outdated) R.string.update_module else R.string.install_module
    internal val canRebootForModule get() = runtime.health in setOf(ModuleHealth.PendingReboot, ModuleHealth.PendingRemoval)
    internal val canManageDaemon get() = available && !runtime.busy && !runtime.refreshing
    internal val socketLabel: Int get() = if (socket) R.string.socket_ready else R.string.socket_unavailable

    internal val moduleNotice: ModuleHealthNotice?
        get() =
            when (runtime.health) {
                ModuleHealth.PendingReboot, ModuleHealth.PendingRemoval, ModuleHealth.Disabled, ModuleHealth.Newer ->
                    runtime.moduleHealthNotice
                ModuleHealth.Missing, ModuleHealth.Outdated ->
                    runtime.moduleHealthNotice?.let {
                        if (canInstallModule) {
                            it.copy(
                                summary =
                                    if (runtime.health == ModuleHealth.Outdated) {
                                        R.string.update_module_runtime_hint
                                    } else {
                                        R.string.install_module_runtime_hint
                                    },
                            )
                        } else {
                            it
                        }
                    }
                else -> null
            }

    internal val moduleVersions: List<UiText>
        get() =
            listOfNotNull(
                runtime.liveModuleVersionLabel?.let { text(R.string.live_module_version, it) },
                runtime.stagedModuleVersionLabel?.let { text(R.string.staged_module_version, it) },
            )

    internal fun moduleNoticeAction(actions: RuntimeActions): (() -> Unit)? =
        when {
            runtime.busy -> null
            canRebootForModule -> actions.askReboot
            canInstallModule -> actions.askInstall
            else -> null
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
                CapabilityRow(R.string.capability_tun, text("/dev/net/tun"), readiness(caps?.kernelTun)),
                CapabilityRow(R.string.doctor_wireguard, text("CONFIG_WIREGUARD"), readiness(caps?.kernelWireGuard)),
                CapabilityRow(R.string.split_tunnel_uid, text("ip rule uidrange (pref 18000)"), split),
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
    internal fun daemonIdentity(): String? {
        val versionLabel = version?.let { "v${it.removePrefix("v")}" }
        val pidLabel = pid?.let { stringResource(R.string.daemon_pid, it) }
        return if (versionLabel != null && pidLabel != null) {
            stringResource(R.string.daemon_version_pid, versionLabel, pidLabel)
        } else {
            versionLabel ?: pidLabel
        }
    }

    @Composable
    fun sessionTraffic(): String {
        val self = runtime.tailscale?.self ?: return stringResource(R.string.unavailable)
        return trafficSummary(self.rxBytes, self.txBytes)
    }

    fun environment(actions: RuntimeActions): SettingSection {
        val checks = runtime.doctor?.checks
        val enabled = runtime.notificationsEnabled
        val notificationCheck =
            SettingEntry.Badge(
                title = text(R.string.doctor_notifications),
                detail = text(if (enabled) R.string.doctor_notifications_granted else R.string.doctor_notifications_denied),
                status = text(if (enabled) R.string.pass else R.string.warning),
                tone = if (enabled) StatusTone.POSITIVE else StatusTone.WARNING,
                click = actions.openNotificationSettings.takeUnless { enabled },
            )
        return SettingSection(
            text(R.string.environment_readiness),
            buildList {
                val summary =
                    if (checks == null) {
                        text(R.string.environment_readiness_hint)
                    } else {
                        text(R.string.environment_ready, checks.count { it.status == "pass" } + (if (enabled) 1 else 0), checks.size + 1)
                    }
                add(SettingEntry.Link(text(R.string.environment_readiness), summary, click = actions.toggleEnvironment))
                if (expanded) {
                    checks.orEmpty().forEach { check ->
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
                                "tun" -> R.string.capability_tun
                                "iptables" -> R.string.doctor_routing
                                "socket" -> R.string.doctor_socket
                                "wireguard" -> R.string.doctor_wireguard
                                else -> null
                            }
                        add(SettingEntry.Badge(title?.let { text(it) } ?: text(check.title), text(check.detail), text(label), tone))
                    }
                    add(notificationCheck)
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

    internal fun rebootIfEligible(
        confirmed: Boolean,
        reboot: () -> Unit,
    ) {
        if (confirmed && canRebootForModule && !runtime.busy) reboot()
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
    val check: () -> Unit,
    val refresh: () -> Unit,
    val install: () -> Unit,
    val reboot: () -> Unit,
    val toggleEnvironment: () -> Unit = {},
    val askInstall: () -> Unit = {},
    val dismissInstall: () -> Unit = {},
    val askReboot: () -> Unit = {},
    val dismissReboot: () -> Unit = {},
    val openNotificationSettings: () -> Unit = {},
)

@Composable
fun RuntimeScreen(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pendingInstallHealth by rememberSaveable { mutableStateOf<ModuleHealth?>(null) }
    var confirmReboot by rememberSaveable { mutableStateOf(false) }
    val requestedHealth = pendingInstallHealth
    val validRequest = state.retainInstallRequest(requestedHealth)
    if (requestedHealth != validRequest) {
        SideEffect { if (pendingInstallHealth == requestedHealth) pendingInstallHealth = null }
    }
    if (!state.canRebootForModule && confirmReboot) SideEffect { confirmReboot = false }
    val renderState =
        state.copy(
            expanded = expanded,
            confirmInstall = validRequest != null,
            confirmReboot = state.canRebootForModule && confirmReboot,
        )
    val callbacks =
        actions.copy(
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
                if (!state.runtime.busy && !state.runtime.refreshing) {
                    actions.refresh()
                    if (state.canManageDaemon) actions.check()
                }
            },
            askInstall = { if (state.canInstallModule && !state.runtime.busy) pendingInstallHealth = state.runtime.health },
            dismissInstall = { pendingInstallHealth = null },
            install = {
                val request = pendingInstallHealth
                pendingInstallHealth = null
                state.installIfEligible(request, actions.install)
            },
            askReboot = { if (state.canRebootForModule && !state.runtime.busy) confirmReboot = true },
            dismissReboot = { confirmReboot = false },
            reboot = {
                val confirmed = confirmReboot
                confirmReboot = false
                state.rebootIfEligible(confirmed, actions.reboot)
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> RuntimeMiuix(renderState, callbacks)
        UiMode.Material -> RuntimeMaterial(renderState, callbacks)
    }
}

@Composable
internal fun RuntimeActionDialog(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    if (state.confirmInstall) {
        val title = stringResource(state.installLabel)
        ConfirmDialog(title, stringResource(R.string.confirm_install), title, actions.dismissInstall, actions.install)
    } else if (state.confirmReboot) {
        val title = stringResource(R.string.reboot_device)
        ConfirmDialog(title, stringResource(R.string.confirm_reboot_device), title, actions.dismissReboot, actions.reboot)
    }
}

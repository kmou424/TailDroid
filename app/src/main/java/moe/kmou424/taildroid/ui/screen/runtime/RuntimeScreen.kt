package moe.kmou424.taildroid.ui.screen.runtime

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.UiMode

data class RuntimeUiState(
    val runtime: RuntimeState,
    val expanded: Boolean = false,
    val editing: Boolean = false,
) {
    val running get() = runtime.module?.daemonRunning == true
    val socket get() = runtime.module?.socketReady == true
    val available get() = runtime.module != null
    val version get() = runtime.module?.tailscaleVersion?.takeIf(String::isNotBlank)
    val pid get() = runtime.module?.daemonPid
    val daemonLabel get() = if (running) R.string.daemon_running else R.string.stopped
    val daemonTone get() = if (running) StatusTone.POSITIVE else StatusTone.NEUTRAL

    @Composable
    fun session(): SettingSection {
        val context = LocalContext.current
        val self = runtime.tailscale?.self
        val traffic =
            self?.let {
                text(
                    R.string.traffic_summary,
                    Formatter.formatShortFileSize(context, it.rxBytes),
                    Formatter.formatShortFileSize(context, it.txBytes),
                )
            } ?: text(R.string.unavailable)
        return SettingSection(
            text(R.string.session_standby),
            listOf(
                SettingEntry.Value(text(R.string.traffic), traffic),
                SettingEntry.Badge(text(R.string.standby), null, text(R.string.standard_always_on), StatusTone.NEUTRAL),
            ),
        )
    }

    fun behavior(actions: RuntimeActions): SettingSection {
        val config = runtime.module?.config
        return SettingSection(
            text(R.string.module_behavior),
            buildList {
                add(
                    SettingEntry.Toggle(text(R.string.auto_start), config?.autoStart == ConfigSwitch.On, available && !runtime.busy) {
                        actions.config(ConfigKey.AUTO_START, it.toString())
                    },
                )
                if (config != null) {
                    add(
                        SettingEntry.Choice(
                            text(R.string.tun_mode),
                            listOf(text(R.string.kernel_tun), text(R.string.userspace)),
                            if (config.tunMode == "kernel") 0 else 1,
                        ) { actions.config(ConfigKey.TUN_MODE, if (it == 0) "kernel" else "userspace") },
                    )
                    add(SettingEntry.Link(text(R.string.taildrop_folder), text(config.taildropDir), actions.editFolder))
                }
            },
        )
    }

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

    fun folderRequest(actions: RuntimeActions) =
        EditRequest(text(R.string.taildrop_folder), runtime.taildropDir) { actions.config(ConfigKey.TAILDROP_DIR, it) }
}

data class RuntimeActions(
    val back: () -> Unit,
    val restart: () -> Unit,
    val config: (ConfigKey, String) -> Unit,
    val check: () -> Unit,
    val toggleEnvironment: () -> Unit = {},
    val editFolder: () -> Unit = {},
    val dismissEdit: () -> Unit = {},
)

@Composable
fun RuntimeScreen(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val renderState = state.copy(expanded = expanded, editing = editing)
    val callbacks =
        actions.copy(
            toggleEnvironment = {
                expanded = !expanded
                if (expanded && state.available && state.runtime.doctor == null) actions.check()
            },
            editFolder = { editing = true },
            dismissEdit = { editing = false },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> RuntimeMiuix(renderState, callbacks)
        UiMode.Material -> RuntimeMaterial(renderState, callbacks)
    }
}

package moe.kmou424.taildroid.ui.screen.settings

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text

enum class SettingsPage(
    val label: Int,
) {
    Appearance(R.string.appearance),
    Accounts(R.string.accounts),
    ExitNode(R.string.exit_node),
    Subnets(R.string.subnet_routes),
    Netcheck(R.string.netcheck),
    Logs(R.string.logs),
    Doctor(R.string.doctor),
    About(R.string.about),
}

enum class RuntimeEdit { Folder, Control }

data class SettingsUiState(
    val runtime: RuntimeState,
    val edit: RuntimeEdit? = null,
) {
    fun sections(actions: SettingsActions): List<SettingSection> {
        val prefs = runtime.preferences
        val config = runtime.module?.config
        return listOf(
            SettingSection(null, listOf(SettingsPage.Appearance, SettingsPage.About).map { link(it, actions) }),
            SettingSection(
                text(R.string.account_routing),
                listOf(SettingsPage.Accounts, SettingsPage.ExitNode, SettingsPage.Subnets).map {
                    link(it, actions)
                },
            ),
            SettingSection(
                text(R.string.dns_access),
                listOf(
                    SettingEntry.Toggle(text(R.string.accept_dns), prefs?.acceptDns == true, prefs != null && !runtime.busy) {
                        actions.options(TailscaleOptions(acceptDns = it))
                    },
                    SettingEntry.Toggle(
                        text(R.string.ssh),
                        prefs?.ssh == true,
                        prefs != null && !runtime.busy,
                    ) { actions.options(TailscaleOptions(ssh = it)) },
                    SettingEntry.Toggle(text(R.string.shields_up), prefs?.shieldsUp == true, prefs != null && !runtime.busy) {
                        actions.options(TailscaleOptions(shieldsUp = it))
                    },
                ),
            ),
            SettingSection(
                text(R.string.daemon_settings),
                buildList {
                    add(
                        SettingEntry.Toggle(
                            text(R.string.auto_start),
                            config?.autoStart == ConfigSwitch.On,
                            config != null && !runtime.busy,
                        ) {
                            actions.config(ConfigKey.AUTO_START, it.toString())
                        },
                    )
                    if (config != null) {
                        val selectedMode = if (config.tunMode == "kernel") 0 else 1
                        add(
                            SettingEntry.Choice(
                                text(R.string.tun_mode),
                                listOf(text(R.string.kernel_tun), text(R.string.userspace)),
                                selectedMode,
                            ) {
                                actions.config(ConfigKey.TUN_MODE, if (it == 0) "kernel" else "userspace")
                            },
                        )
                        add(
                            SettingEntry.Link(
                                text(R.string.receive_folder),
                                text(config.taildropDir),
                            ) { actions.startEdit(RuntimeEdit.Folder) },
                        )
                    }
                    if (runtime.module?.socketReady == true) {
                        add(
                            SettingEntry.Link(
                                text(R.string.control_server),
                                prefs?.controlUrl?.takeIf(String::isNotBlank)?.let(::text),
                            ) {
                                actions.startEdit(RuntimeEdit.Control)
                            },
                        )
                    }
                },
            ),
            SettingSection(
                text(R.string.diagnostics),
                listOf(SettingsPage.Netcheck, SettingsPage.Logs, SettingsPage.Doctor).map { link(it, actions) },
            ),
        )
    }

    fun request(actions: SettingsActions): EditRequest? =
        when (edit) {
            RuntimeEdit.Folder ->
                EditRequest(
                    text(R.string.receive_folder),
                    runtime.taildropDir,
                ) { actions.config(ConfigKey.TAILDROP_DIR, it) }
            RuntimeEdit.Control ->
                EditRequest(
                    text(R.string.control_server),
                    runtime.preferences?.controlUrl.orEmpty(),
                    text(R.string.control_server_hint),
                    actions.controlServer,
                )
            null -> null
        }

    private fun link(
        page: SettingsPage,
        actions: SettingsActions,
    ) = SettingEntry.Link(text(page.label)) { actions.open(page) }
}

data class SettingsActions(
    val open: (SettingsPage) -> Unit,
    val options: (TailscaleOptions) -> Unit,
    val config: (ConfigKey, String) -> Unit,
    val controlServer: (String) -> Unit,
    val startEdit: (RuntimeEdit) -> Unit = {},
    val endEdit: () -> Unit = {},
)

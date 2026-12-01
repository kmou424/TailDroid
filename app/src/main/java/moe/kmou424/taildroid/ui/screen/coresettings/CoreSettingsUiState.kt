package moe.kmou424.taildroid.ui.screen.coresettings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.CoreApplyResult
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.loopbackListenersOverlap
import moe.kmou424.taildroid.core.normalizeLoopbackListen
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.text

internal enum class CoreSetting(
    val key: ConfigKey,
    @param:StringRes val title: Int,
    val read: (ModuleConfig) -> String,
) {
    TailnetMode(ConfigKey.TUN_MODE, R.string.tun_mode, ModuleConfig::tunMode),
    LocalProxy(ConfigKey.PROXY_LISTEN, R.string.local_proxy, ModuleConfig::proxyListen),
    DnsMode(ConfigKey.DNS_MODE, R.string.magic_dns_mode, ModuleConfig::dnsMode),
    DnsForwarder(ConfigKey.DNS_LISTEN, R.string.magic_dns_forwarder, ModuleConfig::dnsListen),
    ;

    fun valueLabel(value: String): UiText =
        when (this) {
            TailnetMode -> text(tailnetModeLabel(value))
            DnsMode -> text(magicDnsModeLabel(value))
            LocalProxy, DnsForwarder -> if (value.isEmpty()) text(R.string.proxy_off) else text(value)
        }
}

internal enum class CoreSettingsDialog(
    val listener: CoreSetting? = null,
    val placeholder: String = "",
) {
    Proxy(CoreSetting.LocalProxy, "127.0.0.1:1099"),
    Dns(CoreSetting.DnsForwarder, "127.0.0.1:1054"),
    Save,
    Leave,
}

internal data class CoreSettingsWarning(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val onClick: () -> Unit,
)

internal data class CoreSettingsUiState(
    val runtime: RuntimeState,
    val overrides: Map<ConfigKey, String> = emptyMap(),
    val dialog: CoreSettingsDialog? = null,
    val saving: Boolean = false,
    val draftBaseline: ModuleConfig? = null,
) {
    private val config get() = runtime.module?.config
    private val saved get() = config ?: draftBaseline ?: ModuleConfig()
    val draft get() =
        saved.copy(
            tunMode = overrides[ConfigKey.TUN_MODE] ?: saved.tunMode,
            proxyListen = overrides[ConfigKey.PROXY_LISTEN] ?: saved.proxyListen,
            dnsMode = overrides[ConfigKey.DNS_MODE] ?: saved.dnsMode,
            dnsListen = overrides[ConfigKey.DNS_LISTEN] ?: saved.dnsListen,
        )
    val pendingChanges get() =
        buildMap {
            for (setting in CoreSetting.entries) {
                overrides[setting.key]?.takeIf { it != setting.read(saved) }?.let { put(setting.key, it) }
            }
        }
    val dirty get() = pendingChanges.isNotEmpty()
    private val idle get() = !runtime.busy && !runtime.refreshing && !saving
    val canSave get() = config != null && idle
    val canRetryRestart get() = runtime.coreRestartRequired && idle
    private val running get() = runtime.module?.daemonRunning == true
    val saveLabel get() = if (running) R.string.save_and_restart else R.string.save
    val saveGuidance get() = if (running) R.string.core_save_restart_hint else R.string.core_save_hint
    val dialogTitle get() =
        when (dialog) {
            CoreSettingsDialog.Leave -> R.string.core_leave_title
            CoreSettingsDialog.Save -> if (running) R.string.core_save_restart_title else R.string.core_save_title
            else -> requireNotNull(dialog?.listener).title
        }
    val listenAddress get() = requireNotNull(dialog?.listener).read(draft)
    private val magicDnsOn get() = runtime.preferences?.acceptDns == true
    private val dnsModeLocked get() = magicDnsOn && draft.tunMode == "userspace"
    private val forwarderEnabled get() = magicDnsOn && draft.effectiveDnsMode == "userspace"

    fun warnings(actions: CoreSettingsActions): List<CoreSettingsWarning> =
        buildList {
            if (runtime.coreRestartRequired) {
                add(CoreSettingsWarning(R.string.core_restart_required, R.string.restart_daemon, actions.restart))
            }
            if (dirty) add(CoreSettingsWarning(R.string.core_unsaved, saveGuidance, actions.askSave))
        }

    fun sections(actions: CoreSettingsActions): List<SettingSection> =
        listOf(
            SettingSection(
                text(R.string.startup_section),
                listOf(
                    SettingEntry.Toggle(text(R.string.auto_start), config?.autoStart == ConfigSwitch.On, config != null && !runtime.busy) {
                        actions.setAutoStart(it)
                    },
                ),
            ),
            SettingSection(
                text(R.string.tailnet_section),
                listOf(
                    modeChoice(CoreSetting.TailnetMode, draft.tunMode, actions),
                    listenRow(CoreSettingsDialog.Proxy, actions),
                ),
            ),
            SettingSection(
                text(R.string.magic_dns),
                listOf(
                    SettingEntry.Toggle(text(R.string.magic_dns), magicDnsOn, runtime.preferences != null && !runtime.busy) {
                        actions.setAcceptDns(it)
                    },
                    modeChoice(
                        CoreSetting.DnsMode,
                        draft.effectiveDnsMode,
                        actions,
                        summary = if (dnsModeLocked) text(R.string.magic_dns_requires_tun) else null,
                    ),
                    listenRow(CoreSettingsDialog.Dns, actions),
                ),
            ),
        )

    private fun modeChoice(
        setting: CoreSetting,
        mode: String,
        actions: CoreSettingsActions,
        summary: UiText? = null,
    ): SettingEntry.Choice =
        SettingEntry.Choice(
            text(setting.title),
            listOf(setting.valueLabel("kernel"), setting.valueLabel("userspace")),
            if (mode == "userspace") 1 else 0,
            summary = summary,
            enabled = canStage(setting.key),
        ) { actions.stage(setting.key, if (it == 0) "kernel" else "userspace") }

    private fun listenRow(
        dialog: CoreSettingsDialog,
        actions: CoreSettingsActions,
    ): SettingEntry.Link {
        val setting = requireNotNull(dialog.listener)
        val address = setting.read(draft)
        return SettingEntry.Link(
            text(setting.title),
            enabled = canEditListen(dialog),
            value = setting.valueLabel(address),
            monospace = address.isNotEmpty(),
        ) { actions.editListen(dialog) }
    }

    fun listenError(address: String): Int? {
        if (normalizeLoopbackListen(address) == null) return R.string.proxy_invalid_listen
        val other = if (dialog == CoreSettingsDialog.Proxy) draft.dnsListen else draft.proxyListen
        return R.string.proxy_duplicate_listen.takeIf { loopbackListenersOverlap(address, other) }
    }

    fun canStage(key: ConfigKey): Boolean {
        if (config == null || saving) return false
        return when (key) {
            ConfigKey.TUN_MODE, ConfigKey.PROXY_LISTEN -> true
            ConfigKey.DNS_MODE -> magicDnsOn && !dnsModeLocked
            ConfigKey.DNS_LISTEN -> forwarderEnabled
            else -> false
        }
    }

    fun canEditListen(dialog: CoreSettingsDialog): Boolean = dialog.listener?.let { canStage(it.key) } == true

    fun isDialogAvailable(dialog: CoreSettingsDialog): Boolean =
        when (dialog) {
            CoreSettingsDialog.Proxy, CoreSettingsDialog.Dns -> canEditListen(dialog)
            CoreSettingsDialog.Save, CoreSettingsDialog.Leave -> true
        }

    @Composable
    fun pendingSummary(): String {
        val changes = mutableListOf<String>()
        val pending = pendingChanges
        for (setting in CoreSetting.entries) {
            val value = pending[setting.key] ?: continue
            changes +=
                stringResource(
                    R.string.core_pending_change,
                    stringResource(setting.title),
                    setting.valueLabel(setting.read(saved)).resolve(),
                    setting.valueLabel(value).resolve(),
                )
        }
        return changes.joinToString("\n") + "\n\n" + stringResource(saveGuidance)
    }
}

@StringRes
internal fun tailnetModeLabel(mode: String) = if (mode == "userspace") R.string.userspace else R.string.kernel_tun

@StringRes
internal fun magicDnsModeLabel(mode: String) = if (mode == "userspace") R.string.userspace else R.string.dns_kernel

internal data class CoreSettingsActions(
    val back: () -> Unit,
    val setAutoStart: (Boolean) -> Unit,
    val options: (TailscaleOptions) -> Unit,
    val applyChanges: (changes: Map<ConfigKey, String>, onFinished: (CoreApplyResult) -> Unit) -> Unit,
    val restart: () -> Unit,
    val stage: (ConfigKey, String) -> Unit = { _, _ -> },
    val editListen: (CoreSettingsDialog) -> Unit = {},
    val stageListen: (String) -> Unit = {},
    val askSave: () -> Unit = {},
    val dismissDialog: () -> Unit = {},
    val discardAndBack: () -> Unit = {},
    val confirmSave: () -> Unit = {},
) {
    fun setAcceptDns(enabled: Boolean) = options(TailscaleOptions(acceptDns = enabled))
}

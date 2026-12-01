package moe.kmou424.taildroid.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ModuleConfig(
    @SerialName("AUTO_START") val autoStart: ConfigSwitch = ConfigSwitch.On,
    @SerialName("TUN_MODE") val tunMode: String = "kernel",
    @SerialName("TUN_NAME") val tunName: String = "tailscale0",
    @SerialName("PORT") val port: String = "41641",
    @SerialName("TAILDROP_DIR") val taildropDir: String = DEFAULT_TAILDROP_DIR,
    @SerialName("TAILDROP_AUTO_RECEIVE") val taildropAutoReceive: ConfigSwitch? = null,
    @SerialName("VERBOSE") val verbose: String = "0",
    @SerialName("EXTRA_DAEMON_FLAGS") val extraDaemonFlags: String = "",
    @SerialName("WAKE_MODE") val wakeMode: String = "off",
    @SerialName("APP_SPLIT_MODE") val appSplitMode: String = "off",
    @SerialName("APP_SPLIT_PACKAGES") val appSplitPackages: String = "",
    @SerialName("PROXY_LISTEN") val proxyListen: String = "",
    @SerialName("DNS_LISTEN") val dnsListen: String = "",
    @SerialName("DNS_MODE") val dnsMode: String = "kernel",
) {
    val effectiveDnsMode: String get() = if (tunMode == "userspace") "userspace" else dnsMode
}

@Serializable
enum class ConfigSwitch {
    @SerialName("true")
    On,

    @SerialName("false")
    Off,
}

@Serializable
data class SocketKeepaliveOffload(
    val wifiSlots: Int = 0,
    val cellularSlots: Int = 0,
)

@Serializable
data class DeviceCapabilities(
    val kernelTun: Boolean = false,
    val kernelWireGuard: Boolean = false,
    val uidSplitTunnel: Boolean = false,
    val liveHotReload: Boolean = false,
    val ipv6Global: Boolean = false,
    val socketKeepaliveOffload: SocketKeepaliveOffload? = null,
)

@Serializable
data class ModuleStatus(
    val moduleVersion: String,
    val moduleVersionCode: Int,
    val daemonRunning: Boolean,
    val daemonPid: Int?,
    val daemonWanted: String,
    val socketReady: Boolean,
    val tailscaleVersion: String?,
    val wakeMode: String,
    val config: ModuleConfig,
    val taildropAutoReceiveRunning: Boolean = false,
    val splitTunnelActive: Boolean = false,
    val capabilities: DeviceCapabilities? = null,
)

@Serializable
data class DoctorReport(
    val checks: List<DoctorCheck>,
)

@Serializable
data class DoctorCheck(
    val id: String,
    val title: String,
    val status: String,
    val detail: String,
)

enum class LogSource(
    val value: String,
) {
    Daemon("daemon"),
    Service("service"),
}

enum class ConfigKey {
    AUTO_START,
    TUN_MODE,
    TUN_NAME,
    PORT,
    PROXY_LISTEN,
    DNS_MODE,
    DNS_LISTEN,
    TAILDROP_DIR,
    TAILDROP_AUTO_RECEIVE,
    VERBOSE,
    EXTRA_DAEMON_FLAGS,
    WAKE_MODE,
    APP_SPLIT_MODE,
    APP_SPLIT_PACKAGES,
}

internal enum class CoreApplyResult { Saved, RestartRequired, Failed }

object TaildroidCtlParser {
    fun status(payload: String): ModuleStatus = WireJson.decodeFromString(payload)

    fun doctor(payload: String): DoctorReport = WireJson.decodeFromString(payload)
}

class TaildroidCtlClient(
    private val runner: CommandRunner,
) {
    suspend fun status(): ModuleStatus = TaildroidCtlParser.status(command("status", "--json"))

    suspend fun installed(): Boolean = runner.execute(ShellEscaper.command("/system/bin/test", "-x", CTL_BIN)).code == 0

    suspend fun startDaemon(): String = command("start")

    suspend fun stopDaemon(): String = command("stop")

    suspend fun restartDaemon(): String = command("restart")

    suspend fun setConfig(
        key: ConfigKey,
        value: String,
    ): String = command("config", "set", key.name, value)

    internal suspend fun applyCoreSettings(
        module: ModuleStatus,
        changes: Map<ConfigKey, String>,
    ): CoreApplyResult {
        if (changes.isEmpty()) return CoreApplyResult.Saved
        for ((key, value) in coreConfigWrites(module.config, changes)) setConfig(key, value)
        if (module.daemonRunning) {
            try {
                restartDaemon()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return CoreApplyResult.RestartRequired
            }
        }
        return CoreApplyResult.Saved
    }

    suspend fun readLogs(
        source: LogSource,
        lines: Int,
    ): String {
        require(lines in 0..2000)
        return command("logs", source.value, "--lines", lines.toString())
    }

    suspend fun receiveTaildropOnce(): String = command("taildrop", "receive", "--once")

    suspend fun doctor(): DoctorReport = TaildroidCtlParser.doctor(command("doctor", "--json"))

    private suspend fun command(vararg args: String): String = runner.run(CTL_BIN, *args)
}

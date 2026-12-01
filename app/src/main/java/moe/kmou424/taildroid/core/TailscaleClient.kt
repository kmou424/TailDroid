package moe.kmou424.taildroid.core

import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonPrimitive
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class TailscaleStatus(
    @SerialName("BackendState") val backendState: String,
    @SerialName("Self") val self: Peer? = null,
    @SerialName("Peer") val peerMap: Map<String, Peer>? = null,
    @SerialName("CurrentTailnet") val tailnet: Tailnet? = null,
    @SerialName("MagicDNSSuffix") val magicDnsSuffix: String? = null,
    @SerialName("AuthURL") val authUrl: String = "",
    @SerialName("Health") val health: List<String>? = null,
    @SerialName("ExitNodeStatus") val exitNode: ExitNode? = null,
    @SerialName("HaveNodeKey") val haveNodeKey: Boolean = false,
    @SerialName("Version") val version: String = "",
    @SerialName("User") val userMap: Map<String, TailscaleUser>? = null,
) {
    val peers: Collection<Peer>
        get() {
            val selfId = self?.id?.takeIf(String::isNotBlank)
            return peerMap?.values.orEmpty().filterNot { it.isSelf || it.id == selfId }
        }

    internal val taildropTargets: List<Peer>
        get() =
            peers.filter { it.canReceiveTaildrop(self?.userId ?: 0L) }.sortedWith(
                compareByDescending<Peer> { it.taildropOnlineEligible }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
}

@Serializable
data class TailscaleUser(
    @SerialName("ID") val id: Long = 0,
    @SerialName("LoginName") val loginName: String = "",
    @SerialName("DisplayName") val displayName: String = "",
)

@Serializable
data class Peer(
    @SerialName("ID") val id: String = "",
    @SerialName("HostName") val hostName: String = "",
    @SerialName("DNSName") val dnsName: String = "",
    @SerialName("OS") val os: String = "",
    @SerialName("TailscaleIPs") val ips: List<String>? = null,
    @SerialName("RxBytes") val rxBytes: Long = 0,
    @SerialName("TxBytes") val txBytes: Long = 0,
    @SerialName("CurAddr") val endpoint: String = "",
    @SerialName("Relay") val relay: String = "",
    @SerialName("Online") val online: Boolean = false,
    @SerialName("Active") val active: Boolean = false,
    @SerialName("ExitNodeOption") val exitNodeOption: Boolean = false,
    @SerialName("PrimaryRoutes") val primaryRoutes: List<String>? = null,
    @SerialName("LastSeen") val lastSeen: String? = null,
    @SerialName("TaildropTarget") val taildropTarget: Int = 0,
    @SerialName("UserID") val userId: Long = 0,
    @SerialName("PeerAPIURL") val peerApiUrls: List<String>? = null,
    @SerialName("AllowedIPs") val allowedIps: List<String>? = null,
    @SerialName("Tags") val tags: List<String>? = null,
    @SerialName("PeerRelay") val peerRelay: String = "",
    @SerialName("ShareeNode") val shareeNode: Boolean = false,
    @SerialName("Created") val created: String? = null,
    @SerialName("KeyExpiry") val keyExpiry: String? = null,
    @SerialName("LastHandshake") val lastHandshake: String? = null,
    @Transient val isSelf: Boolean = false,
) {
    val name: String get() = hostName.ifBlank { dnsName.trimEnd('.').ifBlank { id } }
    val target: String? get() = ips?.firstOrNull()?.takeIf(String::isNotBlank)
}

data class PeerSubnetRoute(
    val cidr: String,
    val primary: Boolean,
)

fun Peer.subnetRoutes(): List<PeerSubnetRoute> {
    val routes = linkedMapOf<String, PeerSubnetRoute>()

    fun add(
        cidr: String,
        primary: Boolean,
    ) {
        val address = cidr.substringBefore('/')
        val prefix = cidr.substringAfter('/', "")
        if (prefix == "0") return
        val ipv6 = ':' in address
        if (prefix == if (ipv6) "128" else "32") {
            val ownAddress = ips.orEmpty().any { it == address || ipv6 && sameIpv6(it, address) }
            if (ownAddress) return
        }
        routes.putIfAbsent(cidr, PeerSubnetRoute(cidr, primary))
    }
    primaryRoutes.orEmpty().forEach { add(it, true) }
    allowedIps.orEmpty().forEach { add(it, false) }
    return routes.values.toList()
}

private val ipv6Literal = Regex("[0-9a-fA-F:.]+")

private fun sameIpv6(
    first: String,
    second: String,
): Boolean =
    ':' in first &&
        ipv6Literal.matches(first) &&
        ipv6Literal.matches(second) &&
        runCatching { InetAddress.getByName(first) == InetAddress.getByName(second) }.getOrDefault(false)

internal fun Peer.isSharedWith(selfUserId: Long): Boolean = shareeNode || (selfUserId != 0L && userId != 0L && userId != selfUserId)

private const val TAILDROP_TARGET_AVAILABLE = 1
private const val TAILDROP_TARGET_OFFLINE = 5

internal val Peer.taildropOnlineEligible: Boolean
    get() = taildropTarget == TAILDROP_TARGET_AVAILABLE

internal fun Peer.canReceiveTaildrop(selfUserId: Long): Boolean =
    target != null &&
        (
            taildropOnlineEligible ||
                // The daemon reports Offline before checking ownership, OS, or PeerAPI.
                taildropTarget == TAILDROP_TARGET_OFFLINE &&
                selfUserId != 0L &&
                userId == selfUserId &&
                !os.equals("tvOS", ignoreCase = true) &&
                !peerApiUrls.isNullOrEmpty()
        )

@Serializable
data class Tailnet(
    @SerialName("Name") val name: String,
    @SerialName("MagicDNSSuffix") val magicDnsSuffix: String = "",
    @SerialName("MagicDNSEnabled") val magicDnsEnabled: Boolean = false,
)

@Serializable
data class ExitNode(
    @SerialName("ID") val id: String,
    @SerialName("Online") val online: Boolean = false,
    @SerialName("TailscaleIPs") val ips: List<String>? = null,
)

@Serializable
data class Account(
    @SerialName("id") val id: String,
    @SerialName("account") val name: String = "",
    @SerialName("tailnet") val tailnet: String = "",
    @SerialName("selected") val active: Boolean = false,
)

@Serializable
data class Netcheck(
    @SerialName("UDP") val udp: Boolean = false,
    @SerialName("IPv4") val ipv4: Boolean = false,
    @SerialName("IPv6") val ipv6: Boolean = false,
    @SerialName("MappingVariesByDestIP") val mappingVaries: JsonPrimitive? = null,
    @SerialName("HairPinning") val hairpinning: JsonPrimitive? = null,
    @SerialName("PreferredDERP") val preferredDerp: Int = 0,
    @SerialName("RegionLatency") val regionLatency: Map<Int, Long>? = null,
    @SerialName("RegionV4Latency") val regionV4Latency: Map<Int, Long>? = null,
    @SerialName("RegionV6Latency") val regionV6Latency: Map<Int, Long>? = null,
)

@Serializable
data class TailscalePreferences(
    @SerialName("RouteAll") val acceptRoutes: Boolean = false,
    @SerialName("CorpDNS") val acceptDns: Boolean = true,
    @SerialName("RunSSH") val ssh: Boolean = false,
    @SerialName("ShieldsUp") val shieldsUp: Boolean = false,
    @SerialName("AutoExitNode") val autoExitNode: String = "",
    @SerialName("ExitNodeAllowLANAccess") val allowLanAccess: Boolean = false,
    @SerialName("AdvertiseRoutes") val advertiseRoutes: List<String>? = null,
    @SerialName("ControlURL") val controlUrl: String = "",
    @SerialName("ExitNodeID") val exitNodeId: String = "",
    @SerialName("ExitNodeIP") val exitNodeIp: String = "",
)

@Serializable
internal data class UpOutput(
    @SerialName("AuthURL") val authUrl: String = "",
    @SerialName("BackendState") val backendState: String = "",
    @SerialName("Error") val error: String = "",
)

object TailscaleStatusParser {
    private val webUrl = Regex("""https?://[^\s<>"'`]+""")
    private val authPrompt = Regex("""^(?:To authenticate, visit\b|Log in at:|To approve your machine, visit\b)""", RegexOption.IGNORE_CASE)
    private val approvalHeading =
        Regex("""^(?:machine approval(?: (?:is )?required)?|admin console|/admin/machines)[:.]?$""", RegexOption.IGNORE_CASE)
    private val approvalAction =
        Regex("""^(?:(?:for machine approval, )?(?:visit|open|go to)(?: the)?)(?: admin console)?[: ]*$""", RegexOption.IGNORE_CASE)

    fun status(payload: String): TailscaleStatus = WireJson.decodeFromString(payload)

    fun netcheck(payload: String): Netcheck = WireJson.decodeFromString(payload)

    fun extractAuthUrl(payload: String): String? {
        val plain = mutableListOf<String>()
        var plainStart = 0
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false
        for (i in payload.indices) {
            val ch = payload[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> if (depth > 0) inString = true
                '{' -> {
                    if (depth == 0) {
                        plain += payload.substring(plainStart, i)
                        start = i
                    }
                    depth++
                }
                '}' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && start >= 0) {
                            val block = payload.substring(start, i + 1)
                            val parsed = runCatching { WireJson.decodeFromString<UpOutput>(block) }.getOrNull()
                            val url = parsed?.authUrl?.trim()?.takeIf(::isValidWebUrl)
                            if (url != null) return url
                            plainStart = i + 1
                            start = -1
                        }
                    }
                }
            }
        }
        if (depth == 0) plain += payload.substring(plainStart)
        return plain.firstNotNullOfOrNull(::extractPromptUrl)
    }

    private fun extractPromptUrl(text: String): String? {
        val lines =
            text
                .lineSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
        var awaitingUrl = false
        for (line in lines) {
            if (awaitingUrl) leadingWebUrl(line)?.let { return it }
            val prompt = authPrompt.find(line)
            val inlineUrl = webUrl.find(line)
            val heading = line.substring(0, inlineUrl?.range?.first ?: line.length).trimEnd(' ', '\t', '(')
            val approval =
                approvalHeading.matches(heading) ||
                    approvalAction.matches(heading) &&
                    (
                        heading.contains("admin console", ignoreCase = true) ||
                            heading.startsWith("for machine approval", ignoreCase = true) ||
                            inlineUrl?.value?.let(::isMachineAdminUrl) == true
                    )
            awaitingUrl = false
            if (prompt != null) {
                val rest = line.substring(prompt.range.last + 1).removePrefix(" (as admin)").trimStart(':', ' ', '\t')
                leadingWebUrl(rest)?.let { return it }
                awaitingUrl = rest.isEmpty()
            } else if (approval) {
                inlineUrl?.value?.let(::leadingWebUrl)?.let { return it }
                awaitingUrl = inlineUrl == null
            }
        }
        return null
    }

    private fun leadingWebUrl(text: String): String? {
        val match = webUrl.matchAt(text.removePrefix("("), 0) ?: return null
        var url = match.value.trimEnd('.', ',', ';', '!', '?', ':', ')', '}')
        if (url.endsWith(']') && url.count { it == ']' } > url.count { it == '[' }) url = url.dropLast(1)
        return url.takeIf(::isValidWebUrl)
    }

    private fun isMachineAdminUrl(value: String): Boolean =
        runCatching { URI(value).path?.trimEnd('/') == "/admin/machines" }.getOrDefault(false)

    internal fun isValidWebUrl(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme in setOf("http", "https") &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port in 1..65535)
    }
}

data class TailscaleOptions(
    val exitNode: String? = null,
    val allowLanAccess: Boolean? = null,
    val acceptRoutes: Boolean? = null,
    val advertiseRoutes: String? = null,
    val acceptDns: Boolean? = null,
    val ssh: Boolean? = null,
    val shieldsUp: Boolean? = null,
) {
    fun flags(): List<String> =
        listOfNotNull(
            exitNode?.let { "--exit-node=$it" },
            allowLanAccess?.let { "--exit-node-allow-lan-access=$it" },
            acceptRoutes?.let { "--accept-routes=$it" },
            advertiseRoutes?.let { "--advertise-routes=$it" },
            acceptDns?.let { "--accept-dns=$it" },
            ssh?.let { "--ssh=$it" },
            shieldsUp?.let { "--shields-up=$it" },
        )
}

class TailscaleClient(
    private val runner: CommandRunner,
    private val cancellableRunner: CommandRunner = CancellableRootRunner(),
) {
    suspend fun status(): TailscaleStatus = TailscaleStatusParser.status(command("status", "--json"))

    suspend fun up(flags: List<String> = emptyList()): String =
        if (flags.isEmpty()) interactiveCommand("up") else interactiveCommand("up", "--json", "--timeout=30s", *flags.toTypedArray())

    // Only a bare up prints the approval URL for a machine already awaiting approval.
    suspend fun upForApproval(): String = interactiveCommand("up", timeoutMs = 20_000)

    suspend fun down(): String = boundedCommand("down")

    suspend fun logout(): String = boundedCommand("logout")

    suspend fun login(flags: List<String>): String = interactiveCommand("login", "--timeout=30s", *flags.toTypedArray())

    suspend fun switchAccount(id: String): String = boundedCommand("switch", "--", id)

    suspend fun switchAccountAllowStopped(id: String): CommandResult =
        withTimeout(20_000) { cancellableRunner.execute(cliCommand("switch", "--", id)) }

    suspend fun resetToEmptyProfile(): String = boundedCommand("debug", "localapi", "PUT", "/localapi/v0/profiles/")

    suspend fun listAccounts(): List<Account> = WireJson.decodeFromString(command("switch", "--list", "--json"))

    suspend fun preferences(): TailscalePreferences = WireJson.decodeFromString(command("debug", "prefs"))

    suspend fun setOptions(options: TailscaleOptions): String = command("set", *options.flags().toTypedArray())

    suspend fun streamPing(
        target: String,
        count: Int = 20,
        timeoutSec: Int = 3,
        onSample: (PingSample) -> Unit,
    ): CommandResult {
        require(count > 0 && timeoutSec > 0)
        val streaming = checkNotNull(cancellableRunner as? StreamingCommandRunner)
        val command = cliCommand("ping", "--until-direct=false", "-c", count.toString(), "--timeout=${timeoutSec}s", "--", target)
        var seq = 0
        return try {
            streaming.streamLines(command) { source, line ->
                if (source == OutputStream.Stdout) {
                    val sample = PingOutputParser.parseLine(line, seq + 1)
                    if (sample != null) {
                        seq++
                        onSample(sample)
                        return@streamLines
                    }
                }
                if (PingOutputParser.isFatalLine(line)) throw FatalPingLine(line.trim())
            }
        } catch (fatal: FatalPingLine) {
            CommandResult("", fatal.line, 1)
        }
    }

    suspend fun probePeerOnce(
        target: String,
        timeoutSec: Int = 2,
    ): PingSample? {
        require(timeoutSec > 0)
        return withTimeoutOrNull((timeoutSec + 5L) * 1_000L) {
            val command = cliCommand("ping", "-c", "1", "--timeout=${timeoutSec}s", "--until-direct=false", "--", target)
            val result = cancellableRunner.execute(command)
            result.output.lineSequence().firstNotNullOfOrNull { line ->
                PingOutputParser.parseLine(line, 1)?.takeIf { result.code == 0 || it.timedOut }
            }
        }
    }

    suspend fun netcheck(): Netcheck = TailscaleStatusParser.netcheck(boundedCommand("netcheck", "--format=json"))

    suspend fun sendFile(
        localPath: String,
        peerTarget: String,
    ): String {
        val target = if (':' in peerTarget && !peerTarget.startsWith("[")) "[$peerTarget]:" else "$peerTarget:"
        return command("file", "cp", "--", localPath, target)
    }

    private suspend fun command(vararg args: String): String = runner.run(TAILSCALE_BIN, "--socket=$SOCKET_PATH", *args)

    private fun cliCommand(vararg args: String): String = ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", *args)

    private suspend fun boundedCommand(vararg args: String): String =
        withTimeout(20_000) { cancellableRunner.run(TAILSCALE_BIN, "--socket=$SOCKET_PATH", *args) }

    private suspend fun interactiveCommand(
        vararg args: String,
        timeoutMs: Long = 35_000,
    ): String =
        withTimeout(timeoutMs) {
            val fullCommand = cliCommand(*args)
            val stoppedEarly = AtomicBoolean()
            val result =
                when (cancellableRunner) {
                    is StreamingCommandRunner ->
                        cancellableRunner.executeUntil(fullCommand) {
                            (TailscaleStatusParser.extractAuthUrl(it) != null).also { matched -> if (matched) stoppedEarly.set(true) }
                        }
                    else -> cancellableRunner.execute(fullCommand)
                }
            val output = listOf(result.output, result.error)
            val authOutput = output.firstOrNull { TailscaleStatusParser.extractAuthUrl(it) != null }
            if (result.code != 0 && !(stoppedEarly.get() && authOutput != null)) throw CommandFailure(result)
            authOutput ?: result.output.ifBlank { result.error }
        }

    private class FatalPingLine(
        val line: String,
    ) : Exception()
}

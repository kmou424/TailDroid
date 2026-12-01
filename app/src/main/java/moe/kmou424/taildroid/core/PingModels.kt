package moe.kmou424.taildroid.core

import java.math.BigDecimal
import java.net.URI

enum class PingPath { Direct, Derp, PeerRelay, Unknown }

data class PingSample(
    val seq: Int,
    val latencyMs: Double?,
    val path: PingPath,
    val via: String,
    val timedOut: Boolean = false,
)

data class CachedLatency(
    val ms: Double,
    val path: PingPath,
    val endpoint: String?,
    val relay: String?,
    val probedAtElapsedMs: Long,
    val targetIp: String,
    val generation: Long,
)

enum class LivePingStatus { Running, Stopped, Completed, Error }

data class LivePingSession(
    val peerId: String,
    val peerName: String,
    val targetIp: String,
    val totalProbes: Int = 20,
    val samples: List<PingSample> = emptyList(),
    val status: LivePingStatus = LivePingStatus.Running,
    val errorMessage: String? = null,
    val sessionId: Long = 0,
)

object PingOutputParser {
    private val pong = Regex("""^pong from .+ \([^()]+\) via (.+) in (\S+)$""")
    private val timeout = Regex("""^ping "[^"]+" timed out$""")
    private val ipv4Endpoint = Regex("""(\d{1,3}(?:\.\d{1,3}){3}):(\d+)""")
    private val ipv6Endpoint = Regex("""\[[^\]]+\]:\d+""")
    private val durationPart = Regex("""(\d+(?:\.\d+)?)(ns|[µμu]s|ms|s|m|h)""")
    private val fatalMessages =
        listOf("no matching peer", "Tailscale is stopped.", "local tailscaled stopped", "unknown peer", "peer's node key has expired")

    fun parseLine(
        line: String,
        seq: Int,
    ): PingSample? {
        val text = line.trim()
        if (timeout.matches(text)) return PingSample(seq, null, PingPath.Unknown, "", timedOut = true)
        val (via, duration) = pong.matchEntire(text)?.destructured ?: return null
        val latency = durationMs(duration) ?: return null
        val path =
            when {
                via.startsWith("peer-relay(") -> PingPath.PeerRelay
                via.startsWith("DERP(") -> PingPath.Derp
                isEndpoint(via) -> PingPath.Direct
                else -> PingPath.Unknown
            }
        return PingSample(seq, latency, path, via)
    }

    fun isFatalLine(line: String): Boolean = fatalMessages.any { line.contains(it, ignoreCase = true) }

    internal fun isNoReply(line: String): Boolean = line.trim().equals("no reply", ignoreCase = true)

    private fun isEndpoint(via: String): Boolean {
        ipv4Endpoint.matchEntire(via)?.let { match ->
            val (ip, port) = match.destructured
            return ip.split('.').all { it.toInt() <= 255 } && port.toIntOrNull()?.let { it in 0..65535 } == true
        }
        if (!ipv6Endpoint.matches(via)) return false
        val endpoint = runCatching { URI("http://$via") }.getOrNull() ?: return false
        return endpoint.host != null && endpoint.port in 0..65535
    }

    private fun durationMs(duration: String): Double? {
        val unsigned = duration.removePrefix("-")
        var ms = BigDecimal.ZERO
        var offset = 0
        while (offset < unsigned.length) {
            val part = durationPart.matchAt(unsigned, offset) ?: return null
            val (number, unit) = part.destructured
            val value = number.toBigDecimal()
            ms +=
                when (unit) {
                    "h" -> value * BigDecimal(3_600_000)
                    "m" -> value * BigDecimal(60_000)
                    "s" -> value.movePointRight(3)
                    "ms" -> value
                    "ns" -> value.movePointLeft(6)
                    else -> value.movePointLeft(3)
                }
            offset = part.range.last + 1
        }
        if (offset == 0) return null
        return (if (duration.startsWith('-')) ms.negate() else ms).toDouble().takeIf(Double::isFinite)
    }
}

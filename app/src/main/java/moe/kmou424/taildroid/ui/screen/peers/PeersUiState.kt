package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.TailscaleUser
import moe.kmou424.taildroid.core.isSharedWith
import moe.kmou424.taildroid.core.subnetRoutes
import moe.kmou424.taildroid.ui.PathStatus
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.formatLatencyMs
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone

enum class PeerFilter(
    val label: Int,
) {
    All(R.string.all),
    Online(R.string.online),
    ExitNodes(R.string.exit_nodes),
    Subnets(R.string.subnets),
}

enum class PeerDevice { Mobile, Desktop, Server, Television }

internal val Peer.device: PeerDevice
    get() =
        when (os.lowercase()) {
            "android", "ios", "ipados" -> PeerDevice.Mobile
            "macos", "darwin", "windows" -> PeerDevice.Desktop
            "tvos" -> PeerDevice.Television
            else -> PeerDevice.Server
        }

internal val Peer.osLabel: String
    get() =
        when (os.lowercase()) {
            "linux" -> "Linux"
            "macos", "darwin" -> "macOS"
            "windows" -> "Windows"
            "android" -> "Android"
            "ios" -> "iOS"
            "ipados" -> "iPadOS"
            "tvos" -> "tvOS"
            else -> os.replaceFirstChar(Char::uppercase)
        }

internal data class PeerBadge(
    val label: UiText,
    val tone: StatusTone = StatusTone.NEUTRAL,
    val monospace: Boolean = false,
)

internal fun Peer.identityBadges(
    selfUserId: Long,
    owner: TailscaleUser? = null,
    detail: Boolean = false,
): List<PeerBadge> =
    buildList {
        if (isSelf) add(PeerBadge(text(R.string.this_device), StatusTone.INFO))
        add(PeerBadge(osLabel.takeIf(String::isNotBlank)?.let(::text) ?: text(R.string.unknown)))
        if (!detail) {
            val routes = subnetRoutes()
            routes.firstOrNull()?.let { add(PeerBadge(text(it.cidr), StatusTone.INFO, monospace = true)) }
            if (routes.size > 1) add(PeerBadge(text("+${routes.size - 1}"), StatusTone.INFO, monospace = true))
        }
        if (exitNodeOption) add(PeerBadge(text(R.string.peer_exit_badge), StatusTone.POSITIVE))
        if (isSharedWith(selfUserId)) {
            add(PeerBadge(text(R.string.peer_shared), StatusTone.WARNING))
        } else if (detail) {
            owner
                ?.displayName
                ?.ifBlank { owner.loginName }
                ?.takeIf(String::isNotBlank)
                ?.let { add(PeerBadge(text(it))) }
        }
        val visibleTags = tags.orEmpty().let { if (detail) it else it.take(1) }
        visibleTags.forEach { add(PeerBadge(text(it), monospace = true)) }
    }

data class PeersUiState(
    val peers: List<NamedPeer>,
    val refreshing: Boolean,
    val query: String = "",
    val filter: PeerFilter = PeerFilter.All,
    val latencies: Map<String, CachedLatency> = emptyMap(),
    val probingPeers: Set<String> = emptySet(),
    val users: Map<Long, TailscaleUser> = emptyMap(),
) {
    private val selfPeer get() = peers.firstOrNull()?.peer?.takeIf { it.isSelf }
    internal val emptyTitle get() = if (peers.isEmpty()) R.string.empty_peers else R.string.empty_peers_filter
    internal val emptyHint get() = if (peers.isEmpty()) R.string.empty_peers_hint else R.string.empty_peers_filter_hint

    internal fun badges(peer: Peer) = peer.identityBadges(selfPeer?.userId ?: 0)

    internal fun pathStatus(peer: Peer): PathStatus {
        val base = peer.pathStatus()
        if (peer.isSelf || !peer.online || peer.active) return base
        val cached = latencies[peer.id]?.takeIf { it.targetIp == peer.target } ?: return base
        return when (cached.path) {
            PingPath.Direct -> PathStatus(text(R.string.direct), StatusTone.POSITIVE)
            PingPath.PeerRelay -> PathStatus(text(R.string.live_ping_peer_relay), StatusTone.INFO)
            PingPath.Derp -> PathStatus(text(R.string.live_ping_derp), StatusTone.INFO)
            PingPath.Unknown -> base
        }
    }

    internal fun latencyReadout(peer: Peer): PathLatency? {
        val target = peer.target ?: return null
        if (peer.isSelf || !peer.online) return null
        val cached = latencies[peer.id]?.takeIf { it.targetIp == target }
        return when {
            cached != null -> PathLatency(text(formatLatencyMs(cached.ms)), latencyTone(cached.ms))
            peer.id in probingPeers -> PathLatency(text(R.string.peer_latency_probing))
            else -> null
        }
    }

    val shown: List<NamedPeer>
        get() {
            val term = query.trim()
            if (term.isEmpty() && filter == PeerFilter.All) return peers
            return peers.filter { row ->
                val peer = row.peer
                val matchesFilter =
                    when (filter) {
                        PeerFilter.All -> true
                        PeerFilter.Online -> peer.online
                        PeerFilter.ExitNodes -> !peer.isSelf && peer.exitNodeOption
                        PeerFilter.Subnets -> peer.subnetRoutes().isNotEmpty()
                    }
                matchesFilter && (term.isEmpty() || row.matches(term))
            }
        }

    private fun NamedPeer.matches(term: String): Boolean {
        fun String?.matches() = this?.contains(term, ignoreCase = true) == true
        val owner = users[peer.userId]
        return heading.matches() ||
            hostname.matches() ||
            peer.dnsName.matches() ||
            peer.os.matches() ||
            peer.osLabel.matches() ||
            owner?.loginName.matches() ||
            owner?.displayName.matches() ||
            peer.ips.orEmpty().any { it.matches() } ||
            peer.tags.orEmpty().any { it.matches() } ||
            peer.subnetRoutes().any { it.cidr.matches() }
    }
}

data class PeersActions(
    val refresh: () -> Unit,
    val open: (Peer) -> Unit,
    val onVisiblePeersChanged: (List<String>) -> Unit,
    val onStopProbing: () -> Unit,
    val search: (String) -> Unit = {},
    val filter: (PeerFilter) -> Unit = {},
)

internal data class PathLatency(
    val label: UiText,
    val tone: StatusTone? = null,
)

private fun latencyTone(ms: Double) =
    when {
        ms < 60.0 -> StatusTone.POSITIVE
        ms <= 150.0 -> StatusTone.WARNING
        else -> StatusTone.ERROR
    }

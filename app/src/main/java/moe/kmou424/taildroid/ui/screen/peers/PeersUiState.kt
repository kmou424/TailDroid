package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer

enum class PeerFilter(
    val label: Int,
) {
    All(R.string.all),
    Online(R.string.online),
    ExitNodes(R.string.exit_nodes),
    Subnets(R.string.subnets),
}

enum class PeerDevice { Mobile, Desktop, Server }

internal val Peer.device: PeerDevice
    get() =
        when (os.lowercase()) {
            "android", "ios", "ipados" -> PeerDevice.Mobile
            "macos", "darwin", "windows" -> PeerDevice.Desktop
            else -> PeerDevice.Server
        }

data class PeersUiState(
    val peers: List<Peer>,
    val refreshing: Boolean,
    val query: String = "",
    val filter: PeerFilter = PeerFilter.All,
) {
    internal val emptyTitle get() = if (peers.isEmpty()) R.string.empty_peers else R.string.empty_peers_filter
    internal val emptyHint get() = if (peers.isEmpty()) R.string.empty_peers_hint else R.string.empty_peers_filter_hint

    val shown: List<Peer> get() =
        peers.filter { peer ->
            val matchesQuery =
                query.isBlank() ||
                    (listOf(peer.name, peer.dnsName, peer.os) + peer.ips.orEmpty()).any { it.contains(query.trim(), ignoreCase = true) }
            matchesQuery &&
                when (filter) {
                    PeerFilter.All -> true
                    PeerFilter.Online -> peer.online
                    PeerFilter.ExitNodes -> peer.exitNodeOption
                    PeerFilter.Subnets -> !peer.primaryRoutes.isNullOrEmpty()
                }
        }
}

data class PeersActions(
    val refresh: () -> Unit,
    val open: (Peer) -> Unit,
    val search: (String) -> Unit = {},
    val filter: (PeerFilter) -> Unit = {},
)

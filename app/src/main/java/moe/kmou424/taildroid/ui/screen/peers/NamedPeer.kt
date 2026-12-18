package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.ui.text

private fun String.unrooted() = trim().trimEnd('.')

internal val TailscaleStatus?.peerDnsSuffix: String
    get() =
        this
            ?.tailnet
            ?.magicDnsSuffix
            .orEmpty()
            .unrooted()
            .ifBlank { this?.magicDnsSuffix.orEmpty().unrooted() }

class NamedPeer(
    val peer: Peer,
    suffix: String,
) {
    val domain = peer.dnsName.unrooted()
    val hostname = peer.hostName.trim()

    // A foreign suffix can belong to a shared peer. Keep the entire address in that case.
    val machineName =
        when {
            '.' !in domain -> domain
            suffix.isNotEmpty() && domain.endsWith(".$suffix", ignoreCase = true) -> domain.dropLast(suffix.length + 1)
            else -> ""
        }
    val heading =
        machineName
            .ifBlank { domain }
            .ifBlank { hostname }
            .ifBlank { peer.id }
            .ifBlank { peer.ips?.firstOrNull(String::isNotBlank).orEmpty() }
    val title get() = if (heading.isBlank()) text(R.string.unknown) else text(heading)
}

internal fun TailscaleStatus?.namedPeers(): List<NamedPeer> {
    if (this == null) return emptyList()
    val suffix = peerDnsSuffix
    val remote = peers
    return buildList(remote.size + 1) {
        remote.mapTo(this) { NamedPeer(it, suffix) }
        sortWith(
            compareByDescending<NamedPeer> { it.peer.online }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.heading }
                .thenBy { it.peer.id },
        )
        self?.let { add(0, NamedPeer(it.copy(isSelf = true), suffix)) }
    }
}

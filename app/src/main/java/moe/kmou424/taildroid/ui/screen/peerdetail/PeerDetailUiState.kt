package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.LivePingSession
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.SelfSystemInfo
import moe.kmou424.taildroid.core.TailscaleUser
import moe.kmou424.taildroid.core.canReceiveTaildrop
import moe.kmou424.taildroid.core.isSharedWith
import moe.kmou424.taildroid.core.subnetRoutes
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.formatLatencyMs
import moe.kmou424.taildroid.ui.screen.peers.NamedPeer
import moe.kmou424.taildroid.ui.screen.peers.identityBadges
import moe.kmou424.taildroid.ui.screen.peers.osLabel
import moe.kmou424.taildroid.ui.text

internal enum class PeerActionKind { Ping, ExitNode, Taildrop }

internal data class PeerQuickAction(
    val kind: PeerActionKind,
    val label: Int,
    val enabled: Boolean,
    val subtitle: Int? = null,
    val run: () -> Unit,
)

internal data class PeerAddress(
    val protocol: Int,
    val value: String,
)

internal data class PeerSpec(
    val label: Int,
    val value: UiText,
    val monospace: Boolean = false,
    val fullWidth: Boolean = false,
)

data class PeerDetailUiState(
    val peer: Peer?,
    val activeExitNode: Boolean,
    val busy: Boolean,
    val cachedLatency: CachedLatency?,
    val livePing: LivePingSession?,
    val selfUserId: Long = 0,
    val owner: TailscaleUser? = null,
    val selfSystemInfo: SelfSystemInfo? = null,
    val tailscaleVersion: String = "",
    val tailnet: String = "",
    val dnsSuffix: String = "",
) {
    private val names = peer?.let { NamedPeer(it, dnsSuffix) }
    internal val title = names?.title ?: text(R.string.peer_details)
    internal val latestLatency = cachedLatency?.takeIf { peer?.isSelf == false && it.targetIp == peer.target }
    internal val formattedLatency get() = latestLatency?.ms?.let(::formatLatencyMs)
    internal val badges get() = peer?.identityBadges(selfUserId, owner, detail = true).orEmpty()
    internal val subnets get() = peer?.subnetRoutes().orEmpty()
    internal val addresses: List<PeerAddress>
        get() =
            buildList {
                val selected = peer ?: return@buildList
                names
                    ?.domain
                    ?.takeIf(String::isNotBlank)
                    ?.let { add(PeerAddress(R.string.magic_dns, it)) }
                selected.ips.orEmpty().filter(String::isNotBlank).forEach {
                    add(PeerAddress(if (':' in it) R.string.ipv6 else R.string.ipv4, it))
                }
            }

    internal fun specs(traffic: String): List<PeerSpec> =
        buildList {
            val selected = peer ?: return@buildList
            val unknown = text(R.string.unknown)
            val absent = text(R.string.peer_spec_unavailable)

            fun value(raw: String?) = raw?.takeIf(String::isNotBlank)?.let(::text) ?: absent
            add(PeerSpec(R.string.peer_machine_name, value(names?.machineName), fullWidth = true))
            add(PeerSpec(R.string.peer_reported_hostname, value(names?.hostname), fullWidth = true))
            val expiry = timestamp(selected.keyExpiry)?.let(::text) ?: text(R.string.peer_key_never)
            val os = selected.osLabel.takeIf(String::isNotBlank)?.let(::text) ?: unknown
            val relay = selected.relay.takeIf(String::isNotBlank)?.let { text(R.string.derp_label, it) } ?: absent
            if (selected.isSelf) {
                val system = selfSystemInfo
                val localOs =
                    if (system != null && system.androidRelease.isNotBlank() && system.sdk > 0) {
                        text(R.string.peer_android_version, system.androidRelease, system.sdk)
                    } else {
                        os
                    }
                add(PeerSpec(R.string.peer_os, localOs))
                add(PeerSpec(R.string.peer_model, value(system?.deviceModel)))
                add(PeerSpec(R.string.peer_kernel, value(system?.kernelRelease), monospace = true, fullWidth = true))
                add(PeerSpec(R.string.peer_tailscaled, value(tailscaleVersion), monospace = true))
                add(PeerSpec(R.string.peer_tailnet, value(tailnet)))
                add(PeerSpec(R.string.peer_key_expiry, expiry))
                add(PeerSpec(R.string.peer_relay, relay, monospace = true))
            } else {
                val ownerName = owner?.loginName?.ifBlank { owner.displayName }
                add(PeerSpec(R.string.peer_os, os))
                add(PeerSpec(R.string.peer_owner, value(ownerName)))
                add(PeerSpec(R.string.peer_key_expiry, expiry))
                add(PeerSpec(R.string.peer_created, value(timestamp(selected.created))))
                add(PeerSpec(R.string.peer_endpoint, value(selected.endpoint), monospace = true))
                if (selected.peerRelay.isNotBlank()) {
                    add(PeerSpec(R.string.live_ping_peer_relay, text(selected.peerRelay), monospace = true))
                } else {
                    add(PeerSpec(R.string.peer_relay, relay, monospace = true))
                }
                add(PeerSpec(R.string.peer_session_traffic, text(traffic), monospace = true))
                add(
                    if (selected.online) {
                        PeerSpec(R.string.peer_last_handshake, value(timestamp(selected.lastHandshake)))
                    } else {
                        PeerSpec(R.string.peer_last_seen, value(timestamp(selected.lastSeen)))
                    },
                )
            }
        }

    internal fun quickActions(actions: PeerDetailActions): List<PeerQuickAction> {
        val selected = peer?.takeUnless { it.isSelf } ?: return emptyList()
        return buildList {
            add(PeerQuickAction(PeerActionKind.Ping, R.string.ping_peer, selected.target != null) { actions.startLivePing(selected) })
            if (selected.exitNodeOption || activeExitNode) {
                add(
                    PeerQuickAction(
                        PeerActionKind.ExitNode,
                        if (activeExitNode) R.string.clear_exit_node else R.string.use_exit_node,
                        !busy && (activeExitNode || selected.target != null),
                    ) { actions.exitNode(if (activeExitNode) "" else selected.target.orEmpty()) },
                )
            }
            val canSend = selected.canReceiveTaildrop(selfUserId)
            add(
                PeerQuickAction(
                    PeerActionKind.Taildrop,
                    R.string.send_via_taildrop,
                    canSend,
                    subtitle =
                        when {
                            canSend -> null
                            selected.isSharedWith(selfUserId) -> R.string.peer_taildrop_shared_blocked
                            else -> R.string.peer_taildrop_unavailable
                        },
                ) {
                    actions.send(selected)
                },
            )
        }
    }
}

private fun timestamp(raw: String?): String? = raw?.takeIf { it.isNotBlank() && !it.startsWith("0001-01-01") && it != "0" }

data class PeerDetailActions(
    val back: () -> Unit,
    val copy: (String, String) -> Unit,
    val startLivePing: (Peer) -> Unit,
    val stopLivePing: () -> Unit,
    val closeLivePing: () -> Unit,
    val exitNode: (String) -> Unit,
    val send: (Peer) -> Unit,
)

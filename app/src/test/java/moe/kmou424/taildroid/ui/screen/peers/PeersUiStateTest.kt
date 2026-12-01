package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.TailscaleUser
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeersUiStateTest {
    private val peer = Peer(id = "peer", ips = listOf("100.64.0.1"), online = true, active = true)
    private val state = PeersUiState(listOf(peer), refreshing = false, probingPeers = setOf(peer.id))

    @Test
    fun formatsCachedLatencyAndUsesUnroundedValuesForSemanticThresholds() {
        val examples =
            listOf(
                Triple(0.0, "< 1 ms", StatusTone.POSITIVE),
                Triple(3.54, "3.5 ms", StatusTone.POSITIVE),
                Triple(59.8, "60 ms", StatusTone.POSITIVE),
                Triple(60.0, "60 ms", StatusTone.WARNING),
                Triple(150.0, "150 ms", StatusTone.WARNING),
                Triple(150.1, "150 ms", StatusTone.ERROR),
            )
        for ((ms, formatted, tone) in examples) {
            assertEquals(PathLatency(text(formatted), tone), withCache(ms).latencyReadout(peer))
        }
    }

    @Test
    fun probingAppearsForIdleOnlinePeersButSelfNeverShowsLatency() {
        val probing = PathLatency(text(R.string.peer_latency_probing))
        assertEquals(probing, state.latencyReadout(peer))
        assertEquals(probing, withCache(18.0, target = "100.64.0.2").latencyReadout(peer))
        assertNull(state.copy(probingPeers = emptySet()).latencyReadout(peer))
        assertNull(state.latencyReadout(peer.copy(ips = null)))
        assertEquals(probing, state.latencyReadout(peer.copy(active = false)))
        assertNull(state.latencyReadout(peer.copy(isSelf = true)))
        assertNull(withCache(18.0).latencyReadout(peer.copy(isSelf = true)))
        assertNull(withCache(18.0).latencyReadout(peer.copy(online = false)))
        assertEquals(PathLatency(text("18 ms"), StatusTone.POSITIVE), withCache(18.0).latencyReadout(peer.copy(active = false)))
    }

    @Test
    fun pinsSelfAndSearchesOwnerTagsAndStandbyCidrs() {
        val self = peer.copy(id = "self", hostName = "Zulu", isSelf = true, userId = 1, allowedIps = listOf("10.0.0.0/8"))
        val router = peer.copy(hostName = "Alpha", userId = 2, tags = listOf("tag:lab"), allowedIps = listOf("192.168.0.0/16"))
        val state =
            PeersUiState(
                listOf(router, peer.copy(id = "offline", online = false)),
                refreshing = false,
                selfPeer = self,
                users = mapOf(2L to TailscaleUser(2, "sample@example.com", "Test Owner")),
            )
        assertEquals(self, state.shown.first())
        assertEquals(listOf(self, router), state.copy(filter = PeerFilter.Online).shown)
        assertEquals(listOf(self, router), state.copy(filter = PeerFilter.Subnets).shown)
        assertEquals(listOf(router), state.copy(filter = PeerFilter.Subnets, query = " 192.168. ").shown)
        assertEquals(listOf(router), state.copy(query = "TAG:lab").shown)
        assertEquals(listOf(router), state.copy(query = "test owner").shown)
        assertEquals(listOf(router), state.copy(query = "example.com").shown)
        assertEquals(listOf(self), state.copy(query = "zulu").shown)
    }

    private fun withCache(
        ms: Double,
        target: String = checkNotNull(peer.target),
    ) = state.copy(latencies = mapOf(peer.id to CachedLatency(ms, PingPath.Direct, null, null, 0, target, 0)))
}

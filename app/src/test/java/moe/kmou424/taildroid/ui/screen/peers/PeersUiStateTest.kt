package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PingPath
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
    fun probingOnlyAppearsForAnActiveOnlinePeerWithoutAMatchingCacheEntry() {
        val probing = PathLatency(text(R.string.peer_latency_probing))
        assertEquals(probing, state.latencyReadout(peer))
        assertEquals(probing, withCache(18.0, target = "100.64.0.2").latencyReadout(peer))
        assertNull(state.copy(probingPeers = emptySet()).latencyReadout(peer))
        assertNull(state.latencyReadout(peer.copy(ips = null)))
        assertNull(state.latencyReadout(peer.copy(active = false)))
        assertNull(withCache(18.0).latencyReadout(peer.copy(online = false)))
        assertEquals(PathLatency(text("18 ms"), StatusTone.POSITIVE), withCache(18.0).latencyReadout(peer.copy(active = false)))
    }

    private fun withCache(
        ms: Double,
        target: String = checkNotNull(peer.target),
    ) = state.copy(latencies = mapOf(peer.id to CachedLatency(ms, PingPath.Direct, null, null, 0, target, 0)))
}

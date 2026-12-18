package moe.kmou424.taildroid.ui.screen.peers

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.core.TailscaleStatusParser
import moe.kmou424.taildroid.core.TailscaleUser
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeersUiStateTest {
    private val peer = Peer(id = "peer", ips = listOf("100.64.0.1"), online = true, active = true)
    private val state = PeersUiState(listOf(NamedPeer(peer, "")), refreshing = false, probingPeers = setOf(peer.id))

    @Test
    fun renameReordersRowsAndReplacesSearchResultsWithoutChangingTargets() {
        fun snapshot(name: String) =
            TailscaleStatusParser.status(
                """
                {
                  "BackendState":"Running","MagicDNSSuffix":"old.net",
                  "CurrentTailnet":{"Name":"lab","MagicDNSSuffix":" LAB.TS.NET. ","MagicDNSEnabled":false},
                  "Self":{"ID":"self","HostName":"Pixel","DNSName":"pixel-1.lab.ts.net."},
                  "Peer":{
                    "b":{"ID":"b","HostName":"Pixel","DNSName":"$name.lab.ts.net.","Online":true,"TailscaleIPs":["100.64.0.2"]},
                    "a":{"ID":"a","HostName":"Pixel","DNSName":"office.lab.ts.net","Online":true,"TailscaleIPs":["100.64.0.1"]},
                    "c":{"ID":"c","DNSName":"alpha.lab.ts.net."}
                  }
                }
                """.trimIndent(),
            )
        val before = state.copy(peers = snapshot("desk").namedPeers())
        assertEquals(listOf("pixel-1", "desk", "office", "alpha"), before.shown.map { it.heading })
        val search = before.copy(query = " DESK ")
        assertEquals(
            "b",
            search.shown
                .single()
                .peer.id,
        )
        val after = search.copy(peers = snapshot("Office").namedPeers())
        assertEquals(emptyList<NamedPeer>(), after.shown)
        assertEquals(listOf("a", "b"), after.copy(query = "office.lab.ts.net").shown.map { it.peer.id })
        assertEquals(listOf("self", "a", "b"), after.copy(query = "pixel").shown.map { it.peer.id })
        val target = after.copy(query = "100.64.0.2").shown.single()
        assertEquals(text("Office"), target.title)
        assertEquals("b", target.peer.id)
        assertEquals("100.64.0.2", target.peer.target)
        assertEquals("Pixel", target.peer.name)
    }

    @Test
    fun legacySuffixIsRemovedOnlyAtLabelBoundaries() {
        val remote = peer.copy(dnsName = "a.b.lab.ts.net")
        val status = TailscaleStatus("Running", peerMap = mapOf("p" to remote), magicDnsSuffix = "lab.ts.net.")
        assertEquals("a.b", status.namedPeers().single().heading)
        assertEquals(
            "a.b.lab.ts.net",
            status
                .copy(magicDnsSuffix = null)
                .namedPeers()
                .single()
                .heading,
        )
        val self = status.copy(self = peer.copy(dnsName = "xlab.ts.net."), peerMap = null)
        assertEquals("xlab.ts.net", self.namedPeers().single().heading)
        assertEquals(
            "n",
            self
                .copy(self = peer.copy(dnsName = "n"))
                .namedPeers()
                .single()
                .heading,
        )
    }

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
                listOf(self, router, peer.copy(id = "offline", online = false)).map { NamedPeer(it, "") },
                refreshing = false,
                users = mapOf(2L to TailscaleUser(2, "sample@example.com", "Test Owner")),
            )

        fun PeersUiState.matches() = shown.map { it.peer }
        assertEquals(self, state.matches().first())
        assertEquals(listOf(self, router), state.copy(filter = PeerFilter.Online).matches())
        assertEquals(listOf(self, router), state.copy(filter = PeerFilter.Subnets).matches())
        assertEquals(listOf(router), state.copy(filter = PeerFilter.Subnets, query = " 192.168. ").matches())
        assertEquals(listOf(router), state.copy(query = "TAG:lab").matches())
        assertEquals(listOf(router), state.copy(query = "test owner").matches())
        assertEquals(listOf(router), state.copy(query = "example.com").matches())
        assertEquals(listOf(self), state.copy(query = "zulu").matches())
    }

    private fun withCache(
        ms: Double,
        target: String = checkNotNull(peer.target),
    ) = state.copy(latencies = mapOf(peer.id to CachedLatency(ms, PingPath.Direct, null, null, 0, target, 0)))
}

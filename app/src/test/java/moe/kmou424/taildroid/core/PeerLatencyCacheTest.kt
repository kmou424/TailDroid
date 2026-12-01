package moe.kmou424.taildroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerLatencyCacheTest {
    private var elapsedMs = 0L
    private val cache = PeerLatencyCache(clock = { elapsedMs })
    private val peer = Peer(id = "peer", ips = listOf("100.64.0.2"), online = true, active = true)
    private val target = checkNotNull(peer.target)
    private val pong = PingSample(1, 0.0, PingPath.Derp, "DERP(hkg)")

    @Test
    fun keepsZeroLatencyUntilTheExactTtlBoundary() {
        cache.recordSuccess(peer.id, pong, target, cache.generation)
        elapsedMs = 59_999
        assertEquals(CachedLatency(0.0, PingPath.Derp, null, "hkg", 0, target, 0), cache.getFresh(peer.id, target))
        assertFalse(cache.shouldAutoProbe(peer, cache.generation))
        elapsedMs++
        assertNull(cache.getFresh(peer.id, target))
        assertTrue(cache.freshEntries().isEmpty())
        assertTrue(cache.shouldAutoProbe(peer, cache.generation))
    }

    @Test
    fun failureCoolsDownForSixtySecondsUnlessALiveSampleSucceeds() {
        cache.recordFailure(peer.id, cache.generation)
        elapsedMs = 59_999
        assertFalse(cache.shouldAutoProbe(peer, cache.generation))
        elapsedMs++
        assertTrue(cache.shouldAutoProbe(peer, cache.generation))
        cache.recordFailure(peer.id, cache.generation)
        cache.recordSuccess(peer.id, pong, target, cache.generation)
        assertEquals(0.0, cache.getFresh(peer.id, target)?.ms)
        assertFalse(cache.shouldAutoProbe(peer, cache.generation))
    }

    @Test
    fun onlyAutoProbesOnlineRemotePeersWithATarget() {
        assertTrue(cache.shouldAutoProbe(peer, cache.generation))
        assertTrue(cache.shouldAutoProbe(peer.copy(active = false), cache.generation))
        assertFalse(cache.shouldAutoProbe(peer.copy(isSelf = true), cache.generation))
        assertFalse(cache.shouldAutoProbe(peer.copy(online = false), cache.generation))
        assertFalse(cache.shouldAutoProbe(peer.copy(ips = null), cache.generation))
    }

    @Test
    fun discardsLateResultsFromOldGenerations() {
        val old = cache.generation
        cache.recordSuccess(peer.id, pong, target, old)
        cache.recordFailure(peer.id, old)
        assertEquals(old + 1, cache.invalidateAll())
        cache.recordSuccess(peer.id, pong, target, old)
        cache.recordFailure(peer.id, old)
        assertFalse(cache.shouldAutoProbe(peer, old))
        assertTrue(cache.shouldAutoProbe(peer, cache.generation))
        assertNull(cache.getFresh(peer.id, target))
    }

    @Test
    fun reconcilesOfflineMissingAndRetargetedPeersIncludingFailures() {
        for (peers in listOf(emptyList(), listOf(peer.copy(online = false)), listOf(peer.copy(ips = listOf("fd7a::3"))))) {
            cache.reconcilePeers(listOf(peer))
            cache.recordSuccess(peer.id, pong, target, cache.generation)
            cache.recordFailure(peer.id, cache.generation)
            cache.reconcilePeers(peers)
            assertNull(cache.getFresh(peer.id, target))
            assertTrue(cache.shouldAutoProbe(peer, cache.generation))
        }
    }

    @Test
    fun newerModalSuccessReplacesTheSharedListResultButTimeoutDoesNot() {
        cache.recordSuccess(peer.id, pong, target, cache.generation)
        elapsedMs = 10
        val direct = PingSample(4, 2.5, PingPath.Direct, "[2001:db8::1]:41641")
        cache.recordSuccess(peer.id, direct, target, cache.generation)
        cache.recordSuccess(peer.id, PingSample(5, null, PingPath.Unknown, "", true), target, cache.generation)
        assertEquals(CachedLatency(2.5, PingPath.Direct, direct.via, null, 10, target, 0), cache.getFresh(peer.id, target))
    }
}

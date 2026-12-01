package moe.kmou424.taildroid.core

import android.os.SystemClock

class PeerLatencyCache(
    private val ttlMs: Long = 60_000L,
    private val failureCooldownMs: Long = 60_000L,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    var generation: Long = 0
        private set
    private val entries = mutableMapOf<String, CachedLatency>()
    private val failures = mutableMapOf<String, Long>()
    private var peerTargets = emptyMap<String, String>()

    fun getFresh(
        peerId: String,
        targetIp: String,
    ): CachedLatency? = entries[peerId]?.takeIf { it.targetIp == targetIp && it.isFresh(clock()) }

    fun freshEntries(): Map<String, CachedLatency> {
        val now = clock()
        return entries.filterValues { it.isFresh(now) }
    }

    fun nextExpiryDelayMs(): Long? {
        val now = clock()
        return (
            entries.values.asSequence().map { it.probedAtElapsedMs + ttlMs } +
                failures.values.asSequence().map { it + failureCooldownMs }
        ).filter { it > now }.minOrNull()?.minus(now)
    }

    fun recordSuccess(
        peerId: String,
        sample: PingSample,
        targetIp: String,
        generation: Long,
    ) {
        if (generation != this.generation || sample.timedOut || sample.latencyMs == null) return
        entries[peerId] =
            CachedLatency(
                ms = sample.latencyMs,
                path = sample.path,
                endpoint = sample.via.takeIf { sample.path == PingPath.Direct },
                relay =
                    sample.via
                        .substringAfter('(')
                        .removeSuffix(")")
                        .takeIf { sample.path == PingPath.Derp || sample.path == PingPath.PeerRelay },
                probedAtElapsedMs = clock(),
                targetIp = targetIp,
                generation = generation,
            )
        failures.remove(peerId)
    }

    fun recordFailure(
        peerId: String,
        generation: Long,
    ) {
        if (generation == this.generation) failures[peerId] = clock()
    }

    fun shouldAutoProbe(
        peer: Peer,
        generation: Long,
    ): Boolean {
        val target = peer.target ?: return false
        return generation == this.generation &&
            peer.canAutoProbe &&
            getFresh(peer.id, target) == null &&
            failures[peer.id]?.let { clock() - it < failureCooldownMs } != true
    }

    fun invalidateAll(): Long {
        entries.clear()
        failures.clear()
        peerTargets = emptyMap()
        return ++generation
    }

    fun reconcilePeers(peers: Collection<Peer>) {
        val targets = peers.filter { it.canAutoProbe }.associate { it.id to checkNotNull(it.target) }
        entries.entries.removeAll { (id, latency) -> targets[id] != latency.targetIp }
        failures.keys.removeAll { id -> id !in targets || (id in peerTargets && targets[id] != peerTargets[id]) }
        peerTargets = targets
    }

    private fun CachedLatency.isFresh(now: Long): Boolean =
        generation == this@PeerLatencyCache.generation && now - probedAtElapsedMs < ttlMs
}

internal val Peer.canAutoProbe: Boolean get() = !isSelf && online && target != null

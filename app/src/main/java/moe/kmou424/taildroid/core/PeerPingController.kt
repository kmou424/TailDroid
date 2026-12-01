package moe.kmou424.taildroid.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class PeerPingController(
    private val scope: CoroutineScope,
    private val tailscale: TailscaleClient,
    private val commandFailed: () -> String,
    private val cache: PeerLatencyCache = PeerLatencyCache(),
    private val onLivePingSyncNeeded: () -> Unit = {},
) {
    private data class Probe(
        val target: String,
        val job: Job,
    )

    private val latencies = MutableStateFlow<Map<String, CachedLatency>>(emptyMap())
    private val probing = MutableStateFlow<Set<String>>(emptySet())
    private val live = MutableStateFlow<LivePingSession?>(null)
    val peerLatencies = latencies.asStateFlow()
    val probingPeers = probing.asStateFlow()
    val livePing = live.asStateFlow()

    // The ViewModel scope owns scheduler state; process readers only send samples into a channel.
    private var peers = emptyMap<String, Peer>()
    private var visibleIds = emptySet<String>()
    private val probeJobs = mutableMapOf<String, Probe>()
    private var staggerJob: Job? = null
    private val livePermit = Semaphore(1)
    private val liveJobs = mutableMapOf<Job, String>()
    private var liveJob: Job? = null
    private var nextSessionId = 0L
    private var expiryJob: Job? = null

    fun updatePeers(peers: Collection<Peer>) {
        this.peers = peers.associateBy(Peer::id)
        cache.reconcilePeers(peers)
        publishLatencies()
        cancelIneligibleProbes()
        scheduleProbes()
    }

    fun invalidate() {
        peers = emptyMap()
        cache.invalidateAll()
        publishLatencies()
        staggerJob?.cancel()
        staggerJob = null
        probeJobs.values.toList().forEach { it.job.cancel() }
        stopLivePing(sync = false)
    }

    fun syncVisiblePeersForProbing(visiblePeerIds: List<String>) {
        visibleIds = visiblePeerIds.toSet()
        publishLatencies()
        cancelIneligibleProbes()
        scheduleProbes()
    }

    fun stopPeerListProbing() {
        visibleIds = emptySet()
        staggerJob?.cancel()
        staggerJob = null
        probeJobs.values.toList().forEach { it.job.cancel() }
    }

    fun startLivePing(peer: Peer) {
        if (peer.isSelf) return
        stopLivePing()
        val target = peer.target ?: return
        val previousProbe = probeJobs[peer.id]?.job
        val generation = cache.generation
        live.value = LivePingSession(peer.id, peer.name, target, sessionId = ++nextSessionId)
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                livePermit.withPermit {
                    previousProbe?.join()
                    runLivePing(peer, target, generation)
                }
            }
        liveJob = job
        liveJobs[job] = peer.id
        previousProbe?.cancel()
        job.invokeOnCompletion {
            scope.launch {
                liveJobs.remove(job)
                if (liveJob === job) liveJob = null
                scheduleProbes()
            }
        }
        job.start()
    }

    fun stopLivePing() = stopLivePing(sync = true)

    private fun stopLivePing(sync: Boolean) {
        liveJob?.cancel()
        val session = live.value
        if (session?.status == LivePingStatus.Running) {
            live.value = session.copy(status = LivePingStatus.Stopped)
            if (sync) onLivePingSyncNeeded()
        }
    }

    fun closeLivePing(peerId: String? = null) {
        val session = live.value ?: return
        if (peerId != null && session.peerId != peerId) return
        stopLivePing(sync = false)
        live.value = null
        onLivePingSyncNeeded()
    }

    private fun scheduleProbes() {
        if (probeJobs.size >= 2 || staggerJob != null) return
        val generation = cache.generation
        for (id in visibleIds) {
            if (id in probeJobs || id in liveJobs.values) continue
            val peer = peers[id] ?: continue
            val target = peer.target ?: continue
            if (!cache.shouldAutoProbe(peer, generation)) continue
            val job = scope.launch(start = CoroutineStart.LAZY) { probePeer(id, target, generation) }
            probeJobs[id] = Probe(target, job)
            job.invokeOnCompletion {
                scope.launch {
                    probeJobs.remove(id)
                    probing.update { it - id }
                    scheduleProbes()
                }
            }
            staggerJob =
                scope.launch {
                    delay(350L)
                    staggerJob = null
                    scheduleProbes()
                }
            job.start()
            return
        }
    }

    private fun cancelIneligibleProbes() {
        probeJobs.toMap().forEach { (id, probe) ->
            val peer = peers[id]
            if (id !in visibleIds || peer?.canAutoProbe != true || peer.target != probe.target) probe.job.cancel()
        }
    }

    private suspend fun probePeer(
        id: String,
        target: String,
        generation: Long,
    ) {
        probing.update { it + id }
        val sample =
            try {
                tailscale.probePeerOnce(target)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        currentCoroutineContext().ensureActive()
        if (peers[id]?.takeIf { it.canAutoProbe }?.target != target) return
        if (sample?.latencyMs != null && !sample.timedOut) {
            cache.recordSuccess(id, sample, target, generation)
        } else {
            cache.recordFailure(id, generation)
        }
        publishLatencies()
    }

    private suspend fun runLivePing(
        peer: Peer,
        target: String,
        generation: Long,
    ) {
        try {
            val result =
                coroutineScope {
                    val samples = Channel<PingSample>(Channel.UNLIMITED)
                    val command =
                        async {
                            try {
                                tailscale.streamPing(target) { samples.trySend(it) }
                            } finally {
                                samples.close()
                            }
                        }
                    var lastSyncedPath: PingPath? = null
                    for (sample in samples) {
                        ensureActive()
                        live.update { it?.copy(samples = it.samples + sample) }
                        if (!sample.timedOut && sample.latencyMs != null && peers[peer.id]?.takeIf { it.canAutoProbe }?.target == target) {
                            cache.recordSuccess(peer.id, sample, target, generation)
                            publishLatencies()
                            if (sample.path != lastSyncedPath) {
                                lastSyncedPath = sample.path
                                onLivePingSyncNeeded()
                            }
                        }
                    }
                    command.await()
                }
            val lines = result.error.lineSequence() + result.output.lineSequence()
            val fatal = lines.firstOrNull(PingOutputParser::isFatalLine)
            val collected = live.value?.samples.orEmpty()
            val allTimedOut = collected.isNotEmpty() && collected.all(PingSample::timedOut)
            val noReply = allTimedOut && lines.any(PingOutputParser::isNoReply)
            val error =
                fatal ?: if (result.code != 0 && !noReply) {
                    result.error.ifBlank { result.output.ifBlank(commandFailed) }
                } else {
                    null
                }
            currentCoroutineContext().ensureActive()
            live.update {
                it?.copy(status = if (error == null) LivePingStatus.Completed else LivePingStatus.Error, errorMessage = error)
            }
            onLivePingSyncNeeded()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            live.update { it?.copy(status = LivePingStatus.Error, errorMessage = commandFailed()) }
            onLivePingSyncNeeded()
        }
    }

    private fun publishLatencies() {
        expiryJob?.cancel()
        // Read the deadline first so an entry expiring between the two reads cannot remain published.
        val delayMs = cache.nextExpiryDelayMs()
        latencies.value = cache.freshEntries()
        expiryJob =
            delayMs?.let {
                scope.launch {
                    delay(it)
                    expiryJob = null
                    publishLatencies()
                    scheduleProbes()
                }
            }
    }
}

package moe.kmou424.taildroid.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PeerPingControllerTest {
    @Test
    fun probesOnlyVisibleActiveOnlinePeersAndKeepsAtMostTwoJobs() =
        runTest {
            val peers =
                listOf(
                    peer(1),
                    peer(2),
                    peer(3),
                    peer(4).copy(active = false),
                    peer(5).copy(online = false),
                    peer(6),
                )
            var active = 0
            var maxActive = 0
            val started = mutableListOf<String>()
            val runner =
                CommandRunner { command ->
                    val target = command.substringAfterLast(" ").trim('\'')
                    started += target
                    active++
                    maxActive = maxOf(maxActive, active)
                    try {
                        if (target == peers[0].target) delay(50) else awaitCancellation()
                        CommandResult("pong from peer ($target) via DERP(hkg) in 1ms", "", 0)
                    } finally {
                        active--
                    }
                }
            val controller = controller(TailscaleClient(runner, runner), backgroundScope) { currentTime }
            controller.updatePeers(peers)
            val visible = peers.dropLast(1).map(Peer::id)
            controller.syncVisiblePeersForProbing(visible)
            controller.syncVisiblePeersForProbing(visible)
            runCurrent()
            assertEquals(setOf("1", "2"), controller.probingPeers.value)
            advanceTimeBy(50)
            runCurrent()
            assertEquals(setOf("2", "3"), controller.probingPeers.value)
            assertEquals(listOf(peers[0].target, peers[1].target, peers[2].target), started)
            assertEquals(2, maxActive)
            controller.stopPeerListProbing()
            runCurrent()
            assertTrue(controller.probingPeers.value.isEmpty())
            assertEquals(0, active)
            val cached = controller.peerLatencies.value.getValue("1")
            assertEquals(1.0, cached.ms, 0.0)
        }

    @Test
    fun livePingWaitsForConflictingProbeCleanupAndPublishesSamplesToSharedCache() =
        runTest {
            val selected = peer(1)
            var probeCleaned = false
            var streamed = false
            val runner =
                object : StreamingStub() {
                    override suspend fun execute(command: String): CommandResult =
                        try {
                            awaitCancellation()
                        } finally {
                            withContext(NonCancellable) {
                                delay(50)
                                probeCleaned = true
                            }
                        }

                    override suspend fun streamLines(
                        command: String,
                        onLine: (OutputStream, String) -> Unit,
                    ): CommandResult {
                        check(probeCleaned)
                        streamed = true
                        onLine(OutputStream.Stdout, "pong from peer (${selected.target}) via DERP(hkg) in 9ms")
                        delay(10)
                        onLine(OutputStream.Stdout, "pong from peer (${selected.target}) via 192.0.2.1:41641 in 1ms")
                        awaitCancellation()
                    }
                }
            val controller = controller(TailscaleClient(runner, runner), backgroundScope) { currentTime }
            controller.updatePeers(listOf(selected))
            controller.syncVisiblePeersForProbing(listOf(selected.id))
            runCurrent()
            assertEquals(setOf(selected.id), controller.probingPeers.value)
            controller.startLivePing(selected)
            runCurrent()
            assertFalse(streamed)
            advanceTimeBy(50)
            runCurrent()
            assertTrue(streamed)
            val first = controller.peerLatencies.value.getValue(selected.id)
            assertEquals(PingPath.Derp, first.path)
            assertEquals(1, checkNotNull(controller.livePing.value).samples.size)
            advanceTimeBy(10)
            runCurrent()
            val latest = controller.peerLatencies.value.getValue(selected.id)
            assertEquals(PingPath.Direct, latest.path)
            controller.stopLivePing()
            runCurrent()
            val stopped = checkNotNull(controller.livePing.value)
            assertEquals(LivePingStatus.Stopped, stopped.status)
            assertEquals(listOf(1, 2), stopped.samples.map(PingSample::seq))
            assertTrue(controller.probingPeers.value.isEmpty())
            controller.closeLivePing()
            assertNull(controller.livePing.value)
            controller.invalidate()
            assertTrue(controller.peerLatencies.value.isEmpty())
        }

    @Test
    fun closesOnlyTheMatchingLivePingSession() =
        runTest {
            val selected = peer(1)
            var running = false
            val runner =
                object : StreamingStub() {
                    override suspend fun streamLines(
                        command: String,
                        onLine: (OutputStream, String) -> Unit,
                    ): CommandResult {
                        running = true
                        try {
                            awaitCancellation()
                        } finally {
                            running = false
                        }
                    }
                }
            val controller = controller(TailscaleClient(runner, runner), backgroundScope) { currentTime }
            controller.startLivePing(selected)
            runCurrent()
            assertTrue(running)

            controller.closeLivePing(peer(2).id)
            runCurrent()
            assertEquals(selected.id, controller.livePing.value?.peerId)
            assertEquals(LivePingStatus.Running, controller.livePing.value?.status)
            assertTrue(running)

            controller.closeLivePing(selected.id)
            assertNull(controller.livePing.value)
            runCurrent()
            assertFalse(running)
        }

    @Test
    fun cachedLatencyExpiresAtSixtySecondsWithoutAnotherPoll() =
        runTest {
            val selected = peer(1)
            var probes = 0
            val runner =
                CommandRunner {
                    probes++
                    CommandResult("pong from peer (${selected.target}) via DERP(hkg) in 1ms", "", 0)
                }
            val controller = controller(TailscaleClient(runner, runner), backgroundScope) { currentTime }
            controller.updatePeers(listOf(selected))
            controller.syncVisiblePeersForProbing(listOf(selected.id))
            runCurrent()
            assertEquals(setOf(selected.id), controller.peerLatencies.value.keys)
            controller.stopPeerListProbing()

            advanceTimeBy(59_999)
            runCurrent()
            assertEquals(setOf(selected.id), controller.peerLatencies.value.keys)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(controller.peerLatencies.value.isEmpty())
            assertEquals(1, probes)
        }

    @Test
    fun distinguishesNoReplyFromAHardError() =
        runTest {
            val selected = peer(2)
            for (terminal in listOf("no reply", "no matching peer")) {
                val runner =
                    object : StreamingStub() {
                        override suspend fun streamLines(
                            command: String,
                            onLine: (OutputStream, String) -> Unit,
                        ): CommandResult {
                            onLine(OutputStream.Stdout, """ping "${selected.target}" timed out""")
                            onLine(OutputStream.Stderr, terminal)
                            return CommandResult("", terminal, 1)
                        }
                    }
                val controller = controller(TailscaleClient(runner, runner), backgroundScope) { currentTime }
                controller.startLivePing(selected)
                runCurrent()
                val session = checkNotNull(controller.livePing.value)
                assertTrue(session.samples.single().timedOut)
                if (terminal == "no reply") {
                    assertEquals(LivePingStatus.Completed, session.status)
                    assertNull(session.errorMessage)
                } else {
                    assertEquals(LivePingStatus.Error, session.status)
                    assertEquals(terminal, session.errorMessage)
                }
            }
        }

    private fun controller(
        client: TailscaleClient,
        scope: CoroutineScope,
        clock: () -> Long,
    ) = PeerPingController(scope, client, { "Command failed" }, PeerLatencyCache(clock = clock))

    private fun peer(id: Int) = Peer(id = id.toString(), ips = listOf("100.64.0.$id"), online = true, active = true)
}

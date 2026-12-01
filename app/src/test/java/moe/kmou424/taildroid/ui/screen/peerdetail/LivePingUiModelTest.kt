package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LivePingSession
import moe.kmou424.taildroid.core.LivePingStatus
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.PingSample
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePingUiModelTest {
    private val session = LivePingSession("peer", "Node", "100.64.0.1")
    private val endpoint = "203.0.113.1:41641"
    private val derp = "DERP(hkg)"
    private val firstDirect = PingSample(1, 0.0, PingPath.Direct, endpoint)
    private val relay = PingSample(1, 87.0, PingPath.Derp, derp)
    private val timeout = PingSample(2, null, PingPath.Unknown, "", timedOut = true)

    @Test
    fun startsWithNoStatsAndComputesMixedRepliesWithoutCountingTimeoutsAsLatency() {
        val empty = LivePingUiModel(session)
        assertEquals(PingStats(), empty.stats)
        assertEquals(text(R.string.live_ping_waiting), empty.verdict.detail)
        assertNull(empty.lossPercent)

        val mixed = listOf(firstDirect, relay.copy(seq = 2), firstDirect.copy(seq = 3, latencyMs = 18.0), timeout.copy(seq = 4))
        val live = LivePingUiModel(session.copy(samples = mixed))
        assertEquals(PingStats(18.0, 35.0, 0.0, 87.0), live.stats)
        assertEquals(25, live.lossPercent)
        assertEquals(text(R.string.live_ping_probing, 4, 20), live.status)
        assertEquals(text(R.string.live_ping_direct_via, endpoint), live.verdict.detail)
        assertEquals(text(R.string.live_ping_relayed_via, derp), LivePingUiModel(session.copy(samples = listOf(relay))).verdict.detail)
    }

    @Test
    fun finalVerdictKeepsDirectEvidenceAndOnlyReportsAnUpgradeAfterAnEarlierRelay() {
        val fromStart = final(firstDirect, relay.copy(seq = 2))
        assertEquals(text(R.string.live_ping_direct_established), fromStart.verdict.title)
        assertEquals(text(R.string.live_ping_direct_via, endpoint), fromStart.verdict.detail)

        val upgraded = final(relay, timeout, firstDirect.copy(seq = 3), status = LivePingStatus.Stopped)
        assertFalse(upgraded.running)
        assertEquals(text(R.string.live_ping_stopped), upgraded.status)
        assertEquals(text(R.string.live_ping_direct_established), upgraded.verdict.title)
        assertEquals(text(R.string.live_ping_switched_direct, derp, 3, endpoint), upgraded.verdict.detail)
    }

    @Test
    fun finalVerdictDistinguishesRelayOnlyTimeoutsAndCommandErrors() {
        val relayed = final(relay, timeout)
        assertEquals(text(R.string.live_ping_direct_not_established), relayed.verdict.title)
        assertEquals(text(R.string.live_ping_all_relayed_via, derp), relayed.verdict.detail)

        val peerRelay = final(relay.copy(path = PingPath.PeerRelay, via = "peer-relay(router)"))
        assertEquals(text(R.string.live_ping_direct_not_established), peerRelay.verdict.title)
        assertEquals(text(R.string.live_ping_all_relayed_via, "peer-relay(router)"), peerRelay.verdict.detail)

        val lost = final(timeout.copy(seq = 1), timeout)
        assertEquals(text(R.string.live_ping_no_reply), lost.verdict.title)
        assertEquals(text(R.string.live_ping_timeout_count, 2), lost.verdict.detail)
        assertEquals(100, lost.lossPercent)
        assertEquals(PingStats(), lost.stats)

        val failed = LivePingUiModel(session.copy(status = LivePingStatus.Error, errorMessage = "no matching peer"))
        assertEquals(text(R.string.live_ping_failed), failed.status)
        assertEquals(text(R.string.live_ping_no_reply), failed.verdict.title)
        assertEquals(text("no matching peer"), failed.verdict.detail)
        assertEquals(text(R.string.live_ping_no_reply), final(status = LivePingStatus.Stopped).verdict.title)
    }

    @Test
    fun fatalErrorAfterPartialRepliesKeepsThePathConclusionAndTheReason() {
        val reason = "peer's node key has expired"
        val failed = session.copy(status = LivePingStatus.Error, errorMessage = reason)
        val direct = LivePingUiModel(failed.copy(samples = listOf(firstDirect)))
        val relayed = LivePingUiModel(failed.copy(samples = listOf(relay, timeout)))

        assertEquals(text(R.string.live_ping_direct_established), direct.verdict.title)
        assertEquals(text(R.string.live_ping_direct_not_established), relayed.verdict.title)
        for (model in listOf(direct, relayed)) {
            assertEquals(text(R.string.live_ping_probe_failed, reason), model.verdict.detail)
            assertEquals(StatusTone.ERROR, model.verdict.tone)
        }
    }

    @Test
    fun peerDetailCanPingWithATargetEvenWhileASeparateActionIsBusy() {
        var started: Peer? = null
        val actions = PeerDetailActions({}, { _, _ -> }, { started = it }, {}, {}, {}, {})
        val peer = Peer(id = "peer", ips = listOf(session.targetIp))
        val state = PeerDetailUiState(peer, activeExitNode = false, busy = true, cachedLatency = null, livePing = null)
        val ping = state.quickActions(actions).single { it.kind == PeerActionKind.Ping }
        assertTrue(ping.enabled)
        ping.run()
        assertEquals(peer, started)
        val missingTarget = state.copy(peer = peer.copy(ips = null))
        assertFalse(missingTarget.quickActions(actions).single { it.kind == PeerActionKind.Ping }.enabled)
    }

    @Test
    fun hidesSelfActionsAndExplainsUnavailableSharedTaildrop() {
        val actions = PeerDetailActions({}, { _, _ -> }, {}, {}, {}, {}, {})
        val shared = Peer(id = "peer", ips = listOf(session.targetIp), userId = 2, online = true)
        val state = PeerDetailUiState(shared, activeExitNode = false, busy = false, cachedLatency = null, livePing = null, selfUserId = 1)

        fun taildropAction(state: PeerDetailUiState) = state.quickActions(actions).single { it.kind == PeerActionKind.Taildrop }

        assertFalse(taildropAction(state).enabled)
        assertEquals(R.string.peer_taildrop_shared_blocked, taildropAction(state).subtitle)
        val allowed = state.copy(peer = shared.copy(taildropTarget = 1))
        assertTrue(taildropAction(allowed).enabled)
        assertNull(taildropAction(allowed).subtitle)
        assertTrue(state.copy(peer = shared.copy(isSelf = true)).quickActions(actions).isEmpty())
    }

    private fun final(
        vararg samples: PingSample,
        status: LivePingStatus = LivePingStatus.Completed,
    ) = LivePingUiModel(session.copy(samples = samples.toList(), status = status))
}

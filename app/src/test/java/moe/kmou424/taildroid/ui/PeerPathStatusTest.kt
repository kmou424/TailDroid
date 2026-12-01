package moe.kmou424.taildroid.ui

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Test

class PeerPathStatusTest {
    @Test
    fun statusUsesSelfOnlineActivityAndPathPrecedence() {
        val direct = Peer(online = true, active = true, endpoint = "192.0.2.1:1", peerRelay = "peer relay", relay = "hkg")
        val peerRelay = direct.copy(endpoint = "")
        val derp = peerRelay.copy(peerRelay = "")
        val cases =
            listOf(
                Triple(direct.copy(isSelf = true, online = false), R.string.this_device, StatusTone.INFO),
                Triple(direct.copy(online = false), R.string.offline, StatusTone.NEUTRAL),
                Triple(direct, R.string.direct, StatusTone.POSITIVE),
                Triple(peerRelay, R.string.live_ping_peer_relay, StatusTone.INFO),
                Triple(derp, R.string.live_ping_derp, StatusTone.INFO),
                Triple(direct.copy(active = false), R.string.idle, StatusTone.NEUTRAL),
                Triple(derp.copy(relay = ""), R.string.idle, StatusTone.NEUTRAL),
            )
        cases.forEach { (peer, label, tone) -> assertEquals(PathStatus(text(label), tone), peer.pathStatus()) }
    }
}

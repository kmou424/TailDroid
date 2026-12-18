package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.ui.screen.peers.peerDnsSuffix
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerDetailUiStateTest {
    private val state = PeerDetailUiState(null, activeExitNode = false, busy = false, cachedLatency = null, livePing = null)

    private fun PeerDetailUiState.field(label: Int) = specs("").single { it.label == label }.value

    @Test
    fun currentSnapshotUpdatesBothNamesAndCopyAddressForSelfAndRemote() {
        for (local in listOf(true, false)) {
            fun details(name: String): PeerDetailUiState {
                val node = Peer(id = "node", hostName = "pixel", dnsName = "$name.lab.ts.net.")
                val status =
                    TailscaleStatus(
                        "Running",
                        self = if (local) node else null,
                        peerMap = if (local) null else mapOf("key" to node),
                        magicDnsSuffix = "lab.ts.net",
                    )
                return state.copy(peer = RuntimeState(tailscale = status).peerById("node"), dnsSuffix = status.peerDnsSuffix)
            }
            val initial = details("pixel")
            assertEquals(local, initial.peer?.isSelf)
            assertEquals(text("pixel"), initial.title)
            assertEquals(text("pixel"), initial.field(R.string.peer_machine_name))
            assertEquals(text("pixel"), initial.field(R.string.peer_reported_hostname))
            val renamed = details("travel-phone")
            assertEquals(text("travel-phone"), renamed.title)
            assertEquals(renamed.title, renamed.field(R.string.peer_machine_name))
            assertEquals(text("pixel"), renamed.field(R.string.peer_reported_hostname))
            assertEquals(PeerAddress(R.string.magic_dns, "travel-phone.lab.ts.net"), renamed.addresses.single())
        }
    }

    @Test
    fun missingValuesDoNotFabricateMachineNamesOrHostnames() {
        val absent = text(R.string.peer_spec_unavailable)
        val hostOnly = state.copy(peer = Peer(hostName = "Pixel", dnsName = " . "))
        assertEquals(text("Pixel"), hostOnly.title)
        assertEquals(absent, hostOnly.field(R.string.peer_machine_name))
        assertTrue(hostOnly.addresses.isEmpty())
        val foreign = state.copy(peer = Peer(dnsName = "n.other.net."), dnsSuffix = "lab.ts.net")
        assertEquals(text("n.other.net"), foreign.title)
        assertEquals(absent, foreign.field(R.string.peer_machine_name))
        assertEquals(absent, foreign.field(R.string.peer_reported_hostname))
        val longName = "a".repeat(63)
        val dnsOnly = foreign.copy(peer = Peer(dnsName = "$longName.lab.ts.net."))
        assertEquals(text(longName), dnsOnly.field(R.string.peer_machine_name))
        assertEquals(absent, dnsOnly.field(R.string.peer_reported_hostname))
        val unnamed = Peer(id = "stable", hostName = " ", ips = listOf("", "100.64.0.1"))
        assertEquals(text("stable"), state.copy(peer = unnamed).title)
        assertEquals(text("100.64.0.1"), state.copy(peer = unnamed.copy(id = "")).title)
        assertEquals(text(R.string.unknown), state.copy(peer = Peer()).title)
        assertEquals(text(R.string.peer_details), state.title)
        assertTrue(state.specs("").isEmpty())
    }
}

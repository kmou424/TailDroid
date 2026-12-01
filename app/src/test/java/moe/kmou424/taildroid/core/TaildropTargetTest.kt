package moe.kmou424.taildroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildropTargetTest {
    private val offline =
        Peer(
            ips = listOf("100.64.0.1"),
            taildropTarget = 5,
            userId = 4_000_000_001L,
            peerApiUrls = listOf("http://100.64.0.1:12345"),
            os = "linux",
        )

    @Test
    fun offlineRequiresSameKnownUserSupportedOsAndPeerApi() {
        assertTrue(offline.canReceiveTaildrop(offline.userId))
        assertFalse(offline.canReceiveTaildrop(offline.userId + 1))
        assertFalse(offline.copy(userId = 0).canReceiveTaildrop(0))
        assertFalse(offline.copy(os = "TVos").canReceiveTaildrop(offline.userId))
        assertFalse(offline.copy(peerApiUrls = null).canReceiveTaildrop(offline.userId))
        assertFalse(offline.copy(peerApiUrls = emptyList()).canReceiveTaildrop(offline.userId))
        assertFalse(offline.copy(ips = null).canReceiveTaildrop(offline.userId))
    }

    @Test
    fun trustsAvailableStatusAndRejectsAllOtherStatuses() {
        assertTrue(offline.copy(online = false, taildropTarget = 1).canReceiveTaildrop(0))
        for (status in listOf(0, 2, 3, 4, 6, 7, 8, 9, 99)) {
            assertFalse("$status", offline.copy(online = true, taildropTarget = status).canReceiveTaildrop(offline.userId))
        }
    }

    @Test
    fun decodesWireFieldsAndSortsOnlineFirstThenAlphabetically() {
        val status =
            TailscaleStatusParser.status(
                """
                {
                  "BackendState":"Running",
                  "Self":{"UserID":4000000001},
                  "Peer":{
                    "z":{"HostName":"zeta","TaildropTarget":1,"UserID":2,"TailscaleIPs":["100.64.0.2"]},
                    "a":{"HostName":"a","TaildropTarget":5,"UserID":4000000001,"PeerAPIURL":["http://peer"],"TailscaleIPs":["100.64.0.3"]},
                    "b":{"HostName":"Bravo","TaildropTarget":1,"TailscaleIPs":["100.64.0.4"]},
                    "c":{"HostName":"charlie","TaildropTarget":5,"UserID":2,"PeerAPIURL":["http://peer"],"TailscaleIPs":["100.64.0.5"]},
                    "m":{"HostName":"Middle","TaildropTarget":5,"UserID":4000000001,"PeerAPIURL":["http://peer"],"TailscaleIPs":["100.64.0.6"]}
                  }
                }
                """.trimIndent(),
            )
        assertEquals(4_000_000_001L, status.self?.userId)
        assertEquals(listOf("http://peer"), status.peerMap?.get("a")?.peerApiUrls)
        assertEquals(listOf("Bravo", "zeta", "a", "Middle"), status.taildropTargets.map(Peer::name))
    }
}

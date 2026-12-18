package moe.kmou424.taildroid.core

import moe.kmou424.taildroid.RuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerIdentityTest {
    @Test
    fun preservesDistinctPeersAndNameFallbacksAcrossCoreVersions() {
        for (version in listOf("1.104.7", "1.106.7")) {
            val status =
                TailscaleStatusParser.status(
                    """
                    {
                      "Version":"$version",
                      "BackendState":"Running",
                      "Self":{"ID":"self","HostName":"phone","DNSName":"device.example."},
                      "Peer":{
                        "a":{"ID":"other","HostName":"phone","DNSName":"other.example.","FutureField":true},
                        "b":{"ID":"dns","DNSName":"fallback.example."},
                        "c":{"ID":"unnamed"}
                      }
                    }
                    """.trimIndent(),
                )
            val runtime = RuntimeState(tailscale = status)
            assertEquals(version, runtime.tailscaleVersion)
            assertEquals("phone", runtime.peerById("self")!!.name)
            assertEquals("phone", runtime.peerById("other")!!.name)
            assertEquals("other.example.", runtime.peerById("other")!!.dnsName)
            assertEquals("fallback.example", runtime.peerById("dns")!!.name)
            assertEquals("unnamed", runtime.peerById("unnamed")!!.name)
        }
    }

    @Test
    fun decodesStatusIdentityAndKeepsSelfOutOfRemoteConsumers() {
        val status =
            TailscaleStatusParser.status(
                """
                {
                  "Version":"1.104.7",
                  "BackendState":"Running",
                  "Self":{"ID":"self","UserID":12},
                  "User":{"12":{"ID":12,"LoginName":"sample@example.com","DisplayName":"Sample User"}},
                  "Peer":{
                    "self-key":{"ID":"self","ExitNodeOption":true,"TaildropTarget":1,"TailscaleIPs":["100.64.0.1"]},
                    "remote-key":{"ID":"remote","Tags":["tag:lab"],"PeerRelay":"relay","ShareeNode":true,
                      "AllowedIPs":["192.168.0.0/16"],"Created":"2025-01-01T00:00:00Z",
                      "KeyExpiry":"2027-01-01T00:00:00Z","LastHandshake":"2026-01-01T00:00:00Z"}
                  }
                }
                """.trimIndent(),
            )
        val runtime = RuntimeState(tailscale = status)
        val remote = runtime.peers.single()
        assertFalse(status.self!!.isSelf)
        assertTrue(runtime.peerById("self")!!.isSelf)
        assertEquals(remote, runtime.peerById("remote"))
        assertTrue(status.taildropTargets.isEmpty())
        assertEquals("1.104.7", runtime.tailscaleVersion)
        assertEquals(TailscaleUser(12, "sample@example.com", "Sample User"), runtime.users[12])
        assertEquals(listOf("tag:lab"), remote.tags)
        assertEquals("relay", remote.peerRelay)
        assertTrue(remote.shareeNode)
        assertEquals(listOf("192.168.0.0/16"), remote.allowedIps)
        assertEquals("2025-01-01T00:00:00Z", remote.created)
        assertEquals("2027-01-01T00:00:00Z", remote.keyExpiry)
        assertEquals("2026-01-01T00:00:00Z", remote.lastHandshake)
    }

    @Test
    fun mergesSubnetRoutesPrimaryFirstWithoutDefaultOrOwnHostRoutes() {
        val peer =
            Peer(
                ips = listOf("100.64.0.1", "fd7a:115c:a1e0::1"),
                primaryRoutes = listOf("192.168.0.0/16", "100.64.0.1/32", "192.168.0.0/16", "0.0.0.0/0"),
                allowedIps =
                    listOf(
                        "fd7a:115c:a1e0:0:0:0:0:1/128",
                        "192.168.0.0/16",
                        "::/0",
                        "10.14.0.0/24",
                        "10.14.0.0/24",
                        "10.14.1.1/32",
                        "fd00::2/128",
                    ),
            )
        assertEquals(
            listOf(
                PeerSubnetRoute("192.168.0.0/16", true),
                PeerSubnetRoute("10.14.0.0/24", false),
                PeerSubnetRoute("10.14.1.1/32", false),
                PeerSubnetRoute("fd00::2/128", false),
            ),
            peer.subnetRoutes(),
        )
    }
}

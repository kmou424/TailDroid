package moe.kmou424.taildroid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import moe.kmou424.taildroid.core.CommandFailure
import moe.kmou424.taildroid.core.CommandResult
import moe.kmou424.taildroid.core.ExitNode
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.core.TailscaleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildroidViewModelTest {
    @Test
    fun detectsCoroutineAndCliInteractiveLoginTimeouts() =
        runTest {
            val timeout = runCatching { withTimeout(1) { awaitCancellation() } }.exceptionOrNull()
            assertTrue(isInteractiveLoginTimeout(checkNotNull(timeout)))
            assertTrue(isInteractiveLoginTimeout(CommandFailure(CommandResult("timeout waiting for Tailscale service", "", 1))))
            assertTrue(isInteractiveLoginTimeout(CommandFailure(CommandResult("", "Error: TIMEOUT WAITING FOR TAILSCALE SERVICE\n", 1))))
            assertFalse(isInteractiveLoginTimeout(CommandFailure(CommandResult("", "timeout waiting for DNS", 1))))
            assertFalse(isInteractiveLoginTimeout(CancellationException()))
            assertFalse(isInteractiveLoginTimeout(IllegalStateException("timeout waiting for Tailscale service")))
        }

    @Test
    fun forcesReauthenticationOnlyForNeedsLoginWithAnExistingKeyAndNoLink() {
        val expired = TailscaleStatus("NeedsLogin", haveNodeKey = true)
        assertEquals(listOf("--force-reauth"), signInFlags(expired, null))
        assertEquals(listOf("--force-reauth"), signInFlags(expired.copy(authUrl = " "), null))
        assertTrue(signInFlags(expired.copy(haveNodeKey = false), null).isEmpty())
        assertTrue(signInFlags(expired.copy(authUrl = "https://login.example"), null).isEmpty())
        assertTrue(signInFlags(expired.copy(backendState = "NeedsMachineAuth"), TailscalePreferences(acceptDns = false)).isEmpty())
        assertTrue(signInFlags(null, TailscalePreferences(acceptDns = false)).isEmpty())
    }

    @Test
    fun preservesNonDefaultPreferencesForBothNewLoginAndReauthentication() {
        val status = TailscaleStatus("NeedsLogin", haveNodeKey = true)
        val preferences =
            TailscalePreferences(
                acceptRoutes = true,
                acceptDns = false,
                ssh = true,
                shieldsUp = true,
                allowLanAccess = true,
                advertiseRoutes = listOf("192.0.2.0/24", "2001:db8::/32"),
                controlUrl = "https://headscale.example",
                autoExitNode = "auto:any",
                exitNodeIp = "100.64.0.2",
            )
        val expected =
            listOf(
                "--accept-dns=false",
                "--accept-routes=true",
                "--ssh=true",
                "--shields-up=true",
                "--exit-node-allow-lan-access=true",
                "--advertise-routes=192.0.2.0/24,2001:db8::/32",
                "--login-server=https://headscale.example",
                "--exit-node=auto:any",
            )
        assertEquals(listOf("--force-reauth") + expected, signInFlags(status, preferences))
        assertEquals(expected, signInFlags(status.copy(haveNodeKey = false), preferences))
        assertEquals(listOf("--force-reauth"), signInFlags(status, TailscalePreferences()))
    }

    @Test
    fun prefersConfiguredExitNodeIpOverTheFirstStatusAddress() {
        val status = TailscaleStatus("NeedsLogin", exitNode = ExitNode("exit", ips = listOf("100.64.0.3", "fd7a:115c:a1e0::3")))
        assertEquals(listOf("--exit-node=100.64.0.2"), signInFlags(status, TailscalePreferences(exitNodeIp = "100.64.0.2")))
        assertEquals(listOf("--exit-node=100.64.0.3"), signInFlags(status, TailscalePreferences()))
    }

    @Test
    fun refreshesFasterDuringTransitionsAndSlowsDownWhenStable() {
        val module = ModuleStatus("v1", 1, true, 42, "running", true, "1.104.7", "off", ModuleConfig())
        val runtime = RuntimeState(ModuleHealth.Ready, module)
        for (backend in listOf("NeedsLogin", "NeedsMachineAuth")) {
            val waiting = runtime.copy(tailscale = TailscaleStatus(backend))
            assertEquals(backend, 1_500L, foregroundRefreshIntervalMs(waiting, 0))
            assertEquals(backend, 1_500L, foregroundRefreshIntervalMs(waiting, 19))
            assertEquals(backend, 5_000L, foregroundRefreshIntervalMs(waiting, 20))
            assertEquals(backend, 1_500L, foregroundRefreshIntervalMs(waiting.copy(module = module.copy(socketReady = false)), 20))
        }
        for (backend in listOf("Starting", "NoState")) {
            assertEquals(backend, 1_500L, foregroundRefreshIntervalMs(runtime.copy(tailscale = TailscaleStatus(backend)), 20))
        }
        assertEquals(1_500L, foregroundRefreshIntervalMs(runtime, 20))
        val running = runtime.copy(tailscale = TailscaleStatus("Running"))
        assertEquals(1_500L, foregroundRefreshIntervalMs(running.copy(module = module.copy(socketReady = false)), 20))
        assertEquals(10_000L, foregroundRefreshIntervalMs(running, 20))
        assertEquals(15_000L, foregroundRefreshIntervalMs(runtime.copy(tailscale = TailscaleStatus("Stopped")), 20))
        val daemonDown = runtime.copy(module = module.copy(daemonRunning = false), tailscale = TailscaleStatus("NeedsLogin"))
        assertEquals(15_000L, foregroundRefreshIntervalMs(daemonDown, 0))
        assertEquals(15_000L, foregroundRefreshIntervalMs(RuntimeState(), 0))
    }
}

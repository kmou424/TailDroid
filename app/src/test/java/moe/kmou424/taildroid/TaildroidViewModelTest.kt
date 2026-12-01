package moe.kmou424.taildroid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import moe.kmou424.taildroid.core.CommandFailure
import moe.kmou424.taildroid.core.CommandResult
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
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
        assertEquals(listOf("--force-reauth"), signInFlags(expired))
        assertEquals(listOf("--force-reauth"), signInFlags(expired.copy(authUrl = " ")))
        assertEquals(emptyList<String>(), signInFlags(expired.copy(haveNodeKey = false)))
        assertEquals(emptyList<String>(), signInFlags(expired.copy(authUrl = "https://login.example")))
        assertEquals(emptyList<String>(), signInFlags(expired.copy(backendState = "NeedsMachineAuth")))
        assertEquals(emptyList<String>(), signInFlags(null))
    }

    @Test
    fun refreshesFasterDuringTransitionsAndSlowsDownWhenStable() {
        val module = ModuleStatus("v1", 1, true, 42, "running", true, "1.104.7", "off", ModuleConfig())
        val runtime = RuntimeState(ModuleHealth.Ready, module)
        for (backend in listOf("NeedsLogin", "NeedsMachineAuth", "Starting", "NoState")) {
            assertEquals(backend, 1_500L, foregroundRefreshIntervalMs(runtime.copy(tailscale = TailscaleStatus(backend))))
        }
        assertEquals(1_500L, foregroundRefreshIntervalMs(runtime))
        val running = runtime.copy(tailscale = TailscaleStatus("Running"))
        assertEquals(1_500L, foregroundRefreshIntervalMs(running.copy(module = module.copy(socketReady = false))))
        assertEquals(10_000L, foregroundRefreshIntervalMs(running))
        assertEquals(15_000L, foregroundRefreshIntervalMs(runtime.copy(tailscale = TailscaleStatus("Stopped"))))
        val daemonDown = runtime.copy(module = module.copy(daemonRunning = false), tailscale = TailscaleStatus("NeedsLogin"))
        assertEquals(15_000L, foregroundRefreshIntervalMs(daemonDown))
        assertEquals(15_000L, foregroundRefreshIntervalMs(RuntimeState()))
    }
}

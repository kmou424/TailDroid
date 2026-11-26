package moe.kmou424.taildroid.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleClientTest {
    @Test
    fun sendsFileWithUnambiguousIpv4AndIpv6Targets() =
        runBlocking {
            val commands = mutableListOf<String>()
            val client =
                TailscaleClient(
                    CommandRunner {
                        commands += it
                        CommandResult("", "", 0)
                    },
                )
            for (target in listOf("100.64.0.1", "fd7a:115c:a1e0::1", "[fd7a:115c:a1e0::1]")) {
                client.sendFile("/files/a b", target)
            }
            assertEquals(
                listOf("100.64.0.1:", "[fd7a:115c:a1e0::1]:", "[fd7a:115c:a1e0::1]:").map { target ->
                    ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "file", "cp", "--", "/files/a b", target)
                },
                commands,
            )
        }

    @Test
    fun parsesAutomaticExitNodePreference() =
        runBlocking {
            val runner = CommandRunner { CommandResult("""{"AutoExitNode":"any","Ignored":true}""", "", 0) }
            assertEquals("any", TailscaleClient(runner).preferences().autoExitNode)
            assertEquals("", TailscaleClient(CommandRunner { CommandResult("{}", "", 0) }).preferences().autoExitNode)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cancelsHungCliActionsAtTheDeadline() =
        runTest {
            var cancelled = 0
            val hanging =
                CommandRunner {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled++
                    }
                }
            val client = TailscaleClient(CommandRunner { error("Expected the cancellable root runner") }, hanging)
            val actions: List<suspend () -> Any> =
                listOf({ client.switchAccount("id") }, client::down, client::logout, { client.ping("peer") }, client::netcheck)
            for ((index, action) in actions.withIndex()) {
                val start = currentTime
                val result = runCatching { action() }
                assertTrue(result.exceptionOrNull() is TimeoutCancellationException)
                assertEquals(20_000L, currentTime - start)
                assertEquals(index + 1, cancelled)
            }
        }
}

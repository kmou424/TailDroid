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
            val actions: List<Pair<Long, suspend () -> Any>> =
                listOf(
                    35_000L to { client.up() },
                    35_000L to { client.login(emptyList()) },
                    20_000L to client::upForApproval,
                    20_000L to { client.switchAccount("id") },
                    20_000L to client::down,
                    20_000L to client::logout,
                    20_000L to { client.ping("peer") },
                    20_000L to client::netcheck,
                )
            for ((index, entry) in actions.withIndex()) {
                val (deadline, action) = entry
                val start = currentTime
                val result = runCatching { action() }
                assertTrue(result.exceptionOrNull() is TimeoutCancellationException)
                assertEquals(deadline, currentTime - start)
                assertEquals(index + 1, cancelled)
            }
        }

    @Test
    fun extractsAuthUrlFromStreamingUpJson() =
        runBlocking {
            val chunks =
                listOf(
                    "{",
                    "  \"BackendState\": \"NeedsLogin\",",
                    "  \"AuthURL\": \"https://login.tailscale.com/a/abc123\"",
                    "}",
                )
            var matched = false
            val streaming =
                object : StreamingCommandRunner {
                    override suspend fun execute(command: String): CommandResult = error("Expected executeUntil")

                    override suspend fun executeUntil(
                        command: String,
                        stopOnStdout: (String) -> Boolean,
                    ): CommandResult {
                        assertEquals(ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "up", "--json", "--timeout=30s"), command)
                        val out = StringBuilder()
                        for (line in chunks) {
                            if (out.isNotEmpty()) out.append('\n')
                            out.append(line)
                            if (stopOnStdout(out.toString())) {
                                matched = true
                                return CommandResult(out.toString(), "", 143)
                            }
                        }
                        return CommandResult(out.toString(), "timeout", 1)
                    }
                }
            val client = TailscaleClient(CommandRunner { error("Expected streaming runner") }, streaming)
            val output = client.up()
            assertTrue(matched)
            assertEquals("https://login.tailscale.com/a/abc123", TailscaleStatusParser.extractAuthUrl(output))
        }

    @Test
    fun loginOmitsJsonAndReturnsTheAuthenticationPromptFromStderr() =
        runBlocking {
            val flag = "--login-server=https://headscale.example"
            val url = "https://headscale.example/register/key"
            val stderr = "To authenticate, visit:\n\n\t$url"
            val streaming =
                object : StreamingCommandRunner {
                    override suspend fun execute(command: String): CommandResult = error("Expected executeUntil")

                    override suspend fun executeUntil(
                        command: String,
                        stopOnStdout: (String) -> Boolean,
                    ): CommandResult {
                        assertEquals(ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "login", "--timeout=30s", flag), command)
                        assertTrue(stopOnStdout(stderr))
                        return CommandResult("Waiting for login", stderr, 0)
                    }
                }
            val client = TailscaleClient(CommandRunner { error("Expected streaming runner") }, streaming)
            assertEquals(url, TailscaleStatusParser.extractAuthUrl(client.login(listOf(flag))))
        }

    @Test
    fun upDoesNotMaskFailuresWhenTheRunnerDidNotStopEarly() =
        runBlocking {
            val url = "https://login.example/a/abc123"
            for (output in listOf("Warning: visit $url", "To authenticate, visit:\n$url")) {
                val result = CommandResult("", output, 1)
                val client = TailscaleClient(CommandRunner { error("Expected cancellable runner") }, CommandRunner { result })
                assertEquals(result, (runCatching { client.up() }.exceptionOrNull() as CommandFailure).result)
            }
        }

    @Test
    fun machineApprovalRequestsTextFromCli() =
        runBlocking {
            val url = "https://headscale.example/admin/machines"
            val runner =
                CommandRunner { command ->
                    assertEquals(ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "up"), command)
                    CommandResult("", "To approve your machine, visit (as admin):\n\n\t$url", 0)
                }
            val client = TailscaleClient(CommandRunner { error("Expected cancellable runner") }, runner)
            assertEquals(url, TailscaleStatusParser.extractAuthUrl(client.upForApproval()))
        }

    @Test
    fun successfulOutputDoesNotFormAPromptAcrossStreams() =
        runBlocking {
            val runner = CommandRunner { CommandResult("To authenticate, visit:", "https://example.com/docs", 0) }
            val client = TailscaleClient(CommandRunner { error("Expected cancellable runner") }, runner)
            assertEquals(null, TailscaleStatusParser.extractAuthUrl(client.up()))
        }

    @Test
    fun netcheckIgnoresStderrWarningWhenRunnerSeparatesStreams() =
        runBlocking {
            val runner =
                CommandRunner {
                    CommandResult(
                        output = """{"UDP":true,"IPv4":true,"PreferredDERP":3}""",
                        error = "# Warning: this JSON format is not yet considered a stable interface",
                        code = 0,
                    )
                }
            val report = TailscaleClient(CommandRunner { error("Expected cancellable runner") }, runner).netcheck()
            assertTrue(report.udp)
            assertEquals(3, report.preferredDerp)
        }
}

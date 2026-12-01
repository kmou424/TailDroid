package moe.kmou424.taildroid.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun upOmitsAllOptionsUnlessExplicitFlagsAreRequested() =
        runBlocking {
            val commands = mutableListOf<String>()
            val runner =
                CommandRunner { command ->
                    commands += command
                    CommandResult("", "", 0)
                }
            val client = TailscaleClient(CommandRunner { error("Expected cancellable runner") }, runner)
            client.up()
            client.up(listOf("--force-reauth"))

            assertEquals(
                listOf(
                    ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "up"),
                    ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "up", "--json", "--timeout=30s", "--force-reauth"),
                ),
                commands,
            )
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
                object : StreamingStub() {
                    override suspend fun executeUntil(
                        command: String,
                        stopOnStdout: (String) -> Boolean,
                    ): CommandResult {
                        assertEquals(
                            ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", "up", "--json", "--timeout=30s", "--force-reauth"),
                            command,
                        )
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
            val output = client.up(listOf("--force-reauth"))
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
                object : StreamingStub() {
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

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun streamsBeyondTwentySecondsAndSequencesOnlyProbeLines() =
        runTest {
            val target = "fd7a:115c:a1e0::4"
            val runner =
                object : StreamingStub() {
                    override suspend fun streamLines(
                        command: String,
                        onLine: (OutputStream, String) -> Unit,
                    ): CommandResult {
                        val expected =
                            ShellEscaper.command(
                                TAILSCALE_BIN,
                                "--socket=$SOCKET_PATH",
                                "ping",
                                "--until-direct=false",
                                "-c",
                                "20",
                                "--timeout=3s",
                                "--",
                                target,
                            )
                        assertEquals(expected, command)
                        onLine(OutputStream.Stderr, "warning")
                        onLine(OutputStream.Stdout, "$target is local Tailscale IP")
                        onLine(OutputStream.Stdout, "pong from peer ($target) via DERP(hkg) in 1ms")
                        delay(75_000)
                        onLine(OutputStream.Stdout, """ping "$target" timed out""")
                        return CommandResult("", "warning", 0)
                    }
                }
            val client = TailscaleClient(runner, runner)
            val samples = mutableListOf<PingSample>()
            val result = client.streamPing(target) { samples += it }
            assertEquals(75_000L, currentTime)
            assertEquals(0, result.code)
            assertEquals(
                listOf(PingSample(1, 1.0, PingPath.Derp, "DERP(hkg)"), PingSample(2, null, PingPath.Unknown, "", true)),
                samples,
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun singleProbeAcceptsDerpAndCancelsAHungCommandAtSevenSeconds() =
        runTest {
            val target = "100.64.0.4"
            var hang = false
            val runner =
                CommandRunner { command ->
                    val expected =
                        ShellEscaper.command(
                            TAILSCALE_BIN,
                            "--socket=$SOCKET_PATH",
                            "ping",
                            "-c",
                            "1",
                            "--timeout=2s",
                            "--until-direct=false",
                            "--",
                            target,
                        )
                    assertEquals(expected, command)
                    if (hang) awaitCancellation()
                    CommandResult("pong from peer ($target) via DERP(hkg) in 0s", "", 0)
                }
            val client = TailscaleClient(runner, runner)
            assertEquals(PingSample(1, 0.0, PingPath.Derp, "DERP(hkg)"), client.probePeerOnce(target))
            hang = true
            assertNull(client.probePeerOnce(target))
            assertEquals(7_000L, currentTime)
        }
}

internal abstract class StreamingStub : StreamingCommandRunner {
    override suspend fun execute(command: String): CommandResult = error("Unexpected command: $command")

    override suspend fun executeUntil(
        command: String,
        stopOnStdout: (String) -> Boolean,
    ): CommandResult = error("Unexpected command: $command")

    override suspend fun streamLines(
        command: String,
        onLine: (OutputStream, String) -> Unit,
    ): CommandResult = error("Unexpected command: $command")
}

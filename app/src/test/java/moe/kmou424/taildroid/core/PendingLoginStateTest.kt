package moe.kmou424.taildroid.core

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingLoginStateTest {
    private val authUrl = "https://login.example/device"
    private val pending = TailscaleStatus("NeedsLogin", authUrl = authUrl)
    private val account = Account("previous", "User", "Tailnet")
    private val other = Account("other", "Another user")
    private val attempt = PendingLoginState.StartingAttempt(account.id, "https://control.example")
    private val statusCommand = cli("status", "--json")
    private val accountsCommand = cli("switch", "--list", "--json")
    private val prefsCommand = cli("debug", "prefs")

    @Test
    fun distinguishesReconciledPendingNewReauthAndStartingAttempt() {
        assertEquals(
            PendingLoginState.PendingNew(authUrl, account.id, attempt.controlUrl),
            reconcilePendingLogin(pending, listOf(account), attempt),
        )
        assertEquals(
            PendingLoginState.PendingNew(authUrl, null, attempt.controlUrl),
            reconcilePendingLogin(pending, emptyList(), null, controlUrl = attempt.controlUrl),
        )
        assertEquals(
            PendingLoginState.PendingReauth(account.id, authUrl),
            reconcilePendingLogin(pending, listOf(account.copy(active = true)), attempt),
        )
        assertEquals(attempt, reconcilePendingLogin(pending.copy(authUrl = ""), listOf(account), attempt, starting = true))
        assertNull(reconcilePendingLogin(pending.copy(authUrl = "not a URL"), emptyList(), null))
        assertNull(reconcilePendingLogin(pending, null, null))
        assertNull(reconcilePendingLogin(pending.copy(backendState = "NeedsMachineAuth"), emptyList(), attempt, starting = true))
        assertNull(reconcilePendingLogin(pending.copy(backendState = "Running"), emptyList(), attempt))
    }

    @Test
    fun cancellationDropsBothBufferedAndLateAuthLinksFromTheOldAttempt() =
        runTest {
            val links = AuthLinkEvents()
            val started = links.advance()
            links.send(started, authUrl)
            val next = links.advance()
            links.send(started, authUrl)
            val currentUrl = "https://login.example/new-attempt"
            links.send(next, currentUrl)
            assertEquals(currentUrl, links.urls.first())
        }

    @Test
    fun restoresRecordedAccountAndAcceptsExitOneOnceSelectionIsVerified() =
        runTest {
            val fixture = scenario(listOf(other, account), pending, "Stopped", "previous", listOf(other, account.copy(active = true)))
            val result = fixture.client.discardPendingLogin(account.id)
            assertTrue(result.cancelled)
            assertEquals(account, result.restored)
            assertEquals(account.id, result.accounts.single(Account::active).id)
            assertEquals("Stopped", result.status.backendState)
            assertEquals("", result.status.authUrl)
            assertEquals(fixture.expectedCommands, fixture.commands)
        }

    @Test
    fun restoresTheOnlyUnselectedSavedAccountAfterRestart() =
        runTest {
            val fixture = scenario(listOf(account), pending, "Stopped", "previous", listOf(account.copy(active = true)))
            assertEquals(account, fixture.client.discardPendingLogin(null).restored)
            assertEquals(fixture.expectedCommands, fixture.commands)
        }

    @Test
    fun resetsEmptyProfileWithoutDeletingSavedAccountsWhenRestoreIsAmbiguous() =
        runTest {
            for (accounts in listOf(emptyList(), listOf(account, other), listOf(account.copy(active = true)))) {
                val kept = accounts.map { it.copy(active = false) }
                val fixture = scenario(accounts, pending, "NeedsLogin", "", kept)
                val result = fixture.client.discardPendingLogin("missing")
                assertTrue(result.cancelled)
                assertNull(result.restored)
                assertEquals(kept, result.accounts)
                assertEquals("", result.status.authUrl)
                assertEquals(fixture.expectedCommands, fixture.commands)
            }
        }

    @Test
    fun ignoresCancellationAfterBrowserCompletionOrTransitionToMachineApproval() =
        runTest {
            for (state in listOf("Running", "NeedsMachineAuth")) {
                val selected = listOf(account.copy(active = true))
                val fixture = scenario(listOf(account), pending.copy(backendState = state), state, null, selected)
                val result = fixture.client.discardPendingLogin(account.id)
                assertFalse(result.cancelled)
                assertEquals(state, result.status.backendState)
                assertEquals(selected, result.accounts)
                assertEquals(fixture.expectedCommands, fixture.commands)
            }
        }

    @Test
    fun verifiesSelectionRatherThanTrustingTheSwitchExitStatus() =
        runTest {
            val fixture = scenario(listOf(account), pending, "Stopped", account.id, listOf(account))
            val failure = runCatching { fixture.client.discardPendingLogin(account.id) }.exceptionOrNull()
            assertTrue(failure is CommandFailure)
            assertEquals(fixture.expectedCommands.dropLast(1), fixture.commands)
        }

    private data class Fixture(
        val client: TailscaleClient,
        val commands: List<String>,
        val expectedCommands: List<String>,
    )

    private fun scenario(
        initial: List<Account>,
        initialStatus: TailscaleStatus,
        finalState: String,
        restoreId: String?,
        final: List<Account>,
    ): Fixture {
        val commands = mutableListOf<String>()
        var mutated = false
        var readStatus = false
        val mutation =
            when (restoreId) {
                null -> null
                "" -> cli("debug", "localapi", "PUT", "/localapi/v0/profiles/")
                else -> cli("switch", "--", restoreId)
            }
        val reads =
            CommandRunner { command ->
                commands += command
                val output =
                    when (command) {
                        accountsCommand -> WireJson.encodeToString(if (mutated || mutation == null && readStatus) final else initial)
                        statusCommand -> {
                            readStatus = true
                            WireJson.encodeToString(if (mutated) TailscaleStatus(finalState) else initialStatus)
                        }
                        prefsCommand -> """{"ControlURL":"https://control.example"}"""
                        else -> error("Unexpected read: $command")
                    }
                CommandResult(output, "", 0)
            }
        val writes =
            CommandRunner { command ->
                commands += command
                check(command == mutation)
                mutated = true
                if (restoreId.isNullOrEmpty()) CommandResult("", "", 0) else CommandResult("Tailscale is stopped.", "", 1)
            }
        val snapshotReads = listOf(accountsCommand, statusCommand)
        val expected = snapshotReads + (mutation?.let { listOf(it) + snapshotReads } ?: listOf(accountsCommand)) + prefsCommand
        return Fixture(TailscaleClient(reads, writes), commands, expected)
    }

    private fun cli(vararg args: String) = ShellEscaper.command(TAILSCALE_BIN, "--socket=$SOCKET_PATH", *args)
}

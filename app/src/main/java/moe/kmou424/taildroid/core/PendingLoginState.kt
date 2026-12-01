package moe.kmou424.taildroid.core

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transform

sealed interface PendingLoginState {
    val authUrl: String?

    data class StartingAttempt(
        val previousAccountId: String?,
        val controlUrl: String = "",
    ) : PendingLoginState {
        override val authUrl: String? = null
    }

    data class PendingNew(
        override val authUrl: String,
        val previousAccountId: String?,
        val controlUrl: String = "",
    ) : PendingLoginState

    data class PendingReauth(
        val accountId: String,
        override val authUrl: String,
    ) : PendingLoginState
}

internal fun reconcilePendingLogin(
    status: TailscaleStatus?,
    accounts: List<Account>?,
    attempt: PendingLoginState.StartingAttempt?,
    starting: Boolean = false,
    controlUrl: String = "",
): PendingLoginState? {
    if (status?.backendState == "NeedsMachineAuth") return null
    if (starting) return attempt
    if (status?.backendState != "NeedsLogin" || accounts == null) return null
    val url = status.authUrl.trim().takeIf(TailscaleStatusParser::isValidWebUrl) ?: return null
    val selected = accounts.firstOrNull(Account::active)
    return if (selected != null) {
        PendingLoginState.PendingReauth(selected.id, url)
    } else {
        PendingLoginState.PendingNew(url, attempt?.previousAccountId, attempt?.controlUrl ?: controlUrl)
    }
}

internal fun restorableAccount(
    accounts: List<Account>,
    previousAccountId: String?,
): Account? = accounts.firstOrNull { it.id == previousAccountId } ?: accounts.singleOrNull()?.takeUnless(Account::active)

internal val Account.displayName: String get() = name.ifBlank { tailnet.ifBlank { id } }

internal class AuthLinkEvents {
    private data class AuthLinkEvent(
        val attemptId: Long,
        val url: String,
    )

    private val events = Channel<AuthLinkEvent>(Channel.BUFFERED)
    var attemptId = 0L
        private set

    val urls =
        events.receiveAsFlow().transform { event ->
            if (event.attemptId == attemptId) emit(event.url)
        }

    fun advance(): Long = ++attemptId

    fun send(
        id: Long,
        url: String,
    ) {
        if (id == attemptId) events.trySend(AuthLinkEvent(id, url))
    }
}

internal data class LoginCancellation(
    val status: TailscaleStatus,
    val accounts: List<Account>,
    val preferences: TailscalePreferences,
    val cancelled: Boolean,
    val restored: Account? = null,
)

internal suspend fun TailscaleClient.discardPendingLogin(previousAccountId: String?): LoginCancellation {
    val accounts = listAccounts()
    val status = status()
    if (status.backendState in setOf("Running", "NeedsMachineAuth")) {
        return LoginCancellation(status, listAccounts(), preferences(), cancelled = false)
    }
    val target = restorableAccount(accounts, previousAccountId)
    val switchResult = if (target != null) switchAccountAllowStopped(target.id) else null
    if (target == null) resetToEmptyProfile()
    val refreshedAccounts = listAccounts()
    val refreshedStatus = status()
    if (target != null && refreshedAccounts.none { it.id == target.id && it.active }) {
        throw CommandFailure(checkNotNull(switchResult))
    }
    return LoginCancellation(refreshedStatus, refreshedAccounts, preferences(), cancelled = true, restored = target)
}

package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.SessionIssue
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface AccountPreferences {
    fun anonymousId(): String?
    fun saveAnonymousId(userId: String)
    fun clearAnonymousId()
    var hadAccountSession: Boolean
    var signedOutNotice: Boolean
}

interface LegacyAccountService {
    fun sessions(): Flow<AuthState>
    suspend fun authenticate(credentials: Credentials.Email)
    suspend fun validate()
    suspend fun refresh()
    suspend fun signOut()
    suspend fun clearSession()
    suspend fun deleteAccount()
    fun issue(error: Throwable): SessionIssue
}

enum class AccountMessage { SignedOut, SignUpFailed, SignInFailed, SignOutFailed, DeletionFailed }

/** One state owner across anonymous, legacy and native account sessions. */
class ManageAccount(
    private val scope: CoroutineScope,
    private val currentServer: () -> ServerConfiguration,
    private val preferences: AccountPreferences,
    private val legacy: LegacyAccountService,
    private val nuvioSession: SessionManager,
    private val newAnonymousId: () -> String,
    private val deleteNativeAccount: suspend (ServerConfiguration) -> Unit,
    private val wipeLocalAccount: () -> Unit,
    private val cancelDeviceLink: () -> Unit,
    private val text: suspend (AccountMessage) -> String,
    private val userFacingError: (Throwable) -> String?,
    private val report: (Throwable, String) -> Unit,
) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var initialized = false
    private var sessionStatusJob: Job? = null
    private var validatedRemoteUserId: String? = null
    private val refreshMutex = Mutex()
    private val activeServer get() = currentServer()

    fun initialize() {
        if (initialized) return
        initialized = true

        val savedAnonId = preferences.anonymousId()
        if (savedAnonId != null) {
            _state.value = AuthState.Authenticated(
                userId = savedAnonId,
                email = null,
                isAnonymous = true,
            )
        }

        val server = activeServer
        sessionStatusJob = scope.launch {
            if (preferences.signedOutNotice) {
                _error.value = text(AccountMessage.SignedOut)
            }
            if (server.isNuvioApi) {
                if (savedAnonId == null) {
                    val user = nuvioSession.restore(server)
                    if (activeServer == server && _state.value == AuthState.Loading) {
                        _state.value = user ?: AuthState.Unauthenticated
                    }
                }
                return@launch
            }
            legacy.sessions().collect { status ->
                if (preferences.anonymousId() != null) return@collect
                when (status) {
                    is AuthState.Authenticated -> {
                        if (!validateRemoteSession(status.userId)) return@collect
                        preferences.hadAccountSession = true
                        preferences.signedOutNotice = false
                        _state.value = status
                    }
                    AuthState.Unauthenticated -> {
                        if (preferences.hadAccountSession) {
                            resetAfterLostSession()
                        } else {
                            _state.value = AuthState.Unauthenticated
                        }
                    }
                    AuthState.Loading -> {
                        if (preferences.anonymousId() == null) {
                            _state.value = AuthState.Loading
                        }
                    }
                }
            }
        }
    }

    private suspend fun validateRemoteSession(userId: String): Boolean {
        if (userId.isBlank() || validatedRemoteUserId == userId) return true

        return runCatching {
            legacy.validate()
            validatedRemoteUserId = userId
            true
        }.getOrElse { e ->
            val invalid = legacy.issue(e).let { if (it.tokenExpired) refreshRejected() else it.invalidSession }
            if (invalid) {
                report(e, "Stored remote session no longer belongs to an active account, clearing local auth")
                clearLocalSessionAfterRemoteInvalidation()
                false
            } else {
                report(e, "Unable to validate stored remote session, keeping cached auth state")
                true
            }
        }
    }

    fun signInAnonymously() {
        _error.value = null
        val userId = newAnonymousId()
        preferences.saveAnonymousId(userId)
        _state.value = AuthState.Authenticated(
            userId = userId,
            email = null,
            isAnonymous = true,
        )
    }

    suspend fun authenticateEmail(credentials: Credentials.Email): Result<Unit> = runCatching {
        _error.value = null
        val server = activeServer
        if (credentials.register) check(server.capabilities.signupEnabled)
        if (server.isNuvioApi) authenticateNuvio(server, credentials) else legacy.authenticate(credentials)
    }.onFailure { error ->
        val message = if (credentials.register) AccountMessage.SignUpFailed else AccountMessage.SignInFailed
        report(error, "Email authentication failed")
        _error.value = userFacingError(error) ?: text(message)
    }

    suspend fun authenticateNuvio(server: ServerConfiguration, credentials: Credentials) {
        val user = nuvioSession.authenticate(server, credentials)
        if (server != activeServer) return
        preferences.clearAnonymousId()
        preferences.signedOutNotice = false
        _state.value = user
    }

    suspend fun onNuvioSessionExpired(server: ServerConfiguration) {
        if (server == activeServer) resetAfterLostSession()
    }

    suspend fun signOut(): Result<Unit> {
        _error.value = null
        val anonymousRead = runCatching { preferences.anonymousId() }
        val wasAnonymous = anonymousRead.getOrNull() != null
        val anonymousClear = runCatching { preferences.clearAnonymousId() }
        preferences.hadAccountSession = false
        preferences.signedOutNotice = false
        validatedRemoteUserId = null
        val server = activeServer
        val remoteSignOut = if (wasAnonymous) {
            Result.success(Unit)
        } else if (server.isNuvioApi) {
            runCatching { nuvioSession.clear(server, revoke = true) }
        } else {
            runCatching { legacy.signOut() }
        }

        val fallbackSessionClear = if (remoteSignOut.isFailure && !server.isNuvioApi) {
            runCatching { legacy.clearSession() }
                .onFailure { error -> report(error, "Failed to clear remote session after sign-out failure") }
        } else {
            Result.success(Unit)
        }
        val localCleanup = runCatching { wipeLocalAccount() }
        _state.value = AuthState.Unauthenticated

        val failure = anonymousRead.exceptionOrNull()
            ?: anonymousClear.exceptionOrNull()
            ?: remoteSignOut.exceptionOrNull()
            ?: fallbackSessionClear.exceptionOrNull()
            ?: localCleanup.exceptionOrNull()
        val cancellation = remoteSignOut.exceptionOrNull() as? CancellationException
            ?: fallbackSessionClear.exceptionOrNull() as? CancellationException
        if (cancellation != null) throw cancellation
        return if (failure == null) {
            Result.success(Unit)
        } else {
            report(failure, "Sign-out did not complete cleanly, all local cleanup steps were attempted")
            _error.value = failure.message ?: runCatching {
                text(AccountMessage.SignOutFailed)
            }.getOrDefault("Sign out failed")
            Result.failure(failure)
        }
    }

    suspend fun prepareForServerSwitch(): Result<Unit> {
        _error.value = null
        cancelDeviceLink()
        val anonymousClear = runCatching { preferences.clearAnonymousId() }
        preferences.hadAccountSession = false
        validatedRemoteUserId = null
        val server = activeServer
        val sessionClear = runCatching {
            if (server.isNuvioApi) nuvioSession.clear(server)
            else legacy.clearSession()
        }
        _state.value = AuthState.Unauthenticated
        val failure = anonymousClear.exceptionOrNull() ?: sessionClear.exceptionOrNull()
        val cancellation = sessionClear.exceptionOrNull() as? CancellationException
        if (cancellation != null) throw cancellation
        return if (failure == null) Result.success(Unit) else Result.failure(failure)
    }

    fun reinitialize() {
        sessionStatusJob?.cancel()
        sessionStatusJob = null
        initialized = false
        validatedRemoteUserId = null
        _state.value = AuthState.Loading
        initialize()
    }

    suspend fun signOutIfSessionInvalid(error: Throwable, source: String): Boolean {
        // Native refresh-token rejection is handled once under nuvioSession's rotation lock.
        if (activeServer.isNuvioApi) return _state.value == AuthState.Unauthenticated
        val invalid = legacy.issue(error).let { if (it.tokenExpired) refreshRejected() else it.deletedAccount }
        if (!invalid) return false

        report(error, "$source failed because the current remote account/session is no longer valid, clearing local auth")
        clearLocalSessionAfterRemoteInvalidation()
        return true
    }

    private suspend fun refreshRejected(): Boolean = refreshMutex.withLock {
        try {
            legacy.refresh()
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            report(e, "remote session refresh failed")
            legacy.issue(e).invalidRefresh
        }
    }

    private suspend fun clearLocalSessionAfterRemoteInvalidation() {
        preferences.hadAccountSession = false
        runCatching {
            legacy.clearSession()
        }.onFailure { e ->
            report(e, "Failed to clear remote session after remote invalidation, continuing local reset")
        }
        resetAfterLostSession()
    }

    private suspend fun resetAfterLostSession() {
        val notice = runCatching { text(AccountMessage.SignedOut) }.getOrNull()
        preferences.clearAnonymousId()
        validatedRemoteUserId = null
        val localCleanup = runCatching { wipeLocalAccount() }
        preferences.hadAccountSession = false
        preferences.signedOutNotice = true
        _error.value = notice
        _state.value = AuthState.Unauthenticated
        localCleanup.onFailure { error ->
            report(error, "Local account cleanup failed after losing the session")
        }
    }

    suspend fun deleteAccount(): Result<Unit> = runCatching {
        _error.value = null
        val server = activeServer
        if (server.isNuvioApi) {
            deleteNativeAccount(server)
            nuvioSession.clear(server)
        } else {
            legacy.deleteAccount()
            preferences.hadAccountSession = false
            legacy.signOut()
        }
        validatedRemoteUserId = null
        try {
            wipeLocalAccount()
        } finally {
            _state.value = AuthState.Unauthenticated
        }
    }.onFailure { e ->
        report(e, "Account deletion failed")
        _error.value = e.message ?: text(AccountMessage.DeletionFailed)
    }

    fun clearError() {
        _error.value = null
    }
}

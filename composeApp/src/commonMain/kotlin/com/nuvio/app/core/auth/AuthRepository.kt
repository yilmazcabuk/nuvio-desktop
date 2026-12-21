package com.nuvio.app.core.auth

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.application.AccountMessage
import com.nuvio.app.core.auth.application.AccountPreferences
import com.nuvio.app.core.auth.application.Credentials
import com.nuvio.app.core.auth.application.LegacyAccountService
import com.nuvio.app.core.auth.application.ManageAccount
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapNotNull
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private const val KEY_HAD_ACCOUNT_SESSION = "had_account_session"
private const val KEY_SIGNED_OUT_NOTICE = "signed_out_notice"

private object InstalledAccountPreferences : AccountPreferences {
    override fun anonymousId() = AuthStorage.loadAnonymousUserId()
    override fun saveAnonymousId(userId: String) = AuthStorage.saveAnonymousUserId(userId)
    override fun clearAnonymousId() = AuthStorage.clearAnonymousUserId()

    override var hadAccountSession: Boolean
        get() = AuthStorage.loadFlag(KEY_HAD_ACCOUNT_SESSION)
        set(value) = AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, value)
    override var signedOutNotice: Boolean
        get() = AuthStorage.loadFlag(KEY_SIGNED_OUT_NOTICE)
        set(value) = AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, value)
}

private object SupabaseAccounts : LegacyAccountService {
    override fun sessions() = SupabaseProvider.client.auth.sessionStatus.mapNotNull { status ->
        when (status) {
            is SessionStatus.Authenticated -> {
                val user = status.session.user
                AuthState.Authenticated(user?.id.orEmpty(), user?.email, isAnonymous = false)
            }
            is SessionStatus.NotAuthenticated -> AuthState.Unauthenticated
            is SessionStatus.Initializing -> AuthState.Loading
            is SessionStatus.RefreshFailure -> null
        }
    }

    override suspend fun authenticate(credentials: Credentials.Email) {
        if (credentials.register) {
            SupabaseProvider.client.auth.signUpWith(Email) {
                email = credentials.email
                password = credentials.password
            }
        } else {
            SupabaseProvider.client.auth.signInWith(Email) {
                email = credentials.email
                password = credentials.password
            }
        }
    }

    override suspend fun validate() { SupabaseProvider.client.auth.retrieveUserForCurrentSession(false) }
    override suspend fun refresh() { SupabaseProvider.client.auth.refreshCurrentSession() }
    override suspend fun signOut() { SupabaseProvider.client.auth.signOut() }
    override suspend fun clearSession() { SupabaseProvider.client.auth.clearSession() }
    override suspend fun deleteAccount() { SupabaseProvider.client.functions.invoke("delete-account") }
    override fun issue(error: Throwable) = error.sessionIssue()
}

object AuthRepository {
    private val log = Logger.withTag("AuthRepository")

    @OptIn(ExperimentalUuidApi::class)
    private val account: ManageAccount = ManageAccount(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        currentServer = { ServerConfigurationRepository.active.value },
        preferences = InstalledAccountPreferences,
        legacy = SupabaseAccounts,
        nuvioSession = nuvioSession,
        newAnonymousId = { Uuid.random().toString() },
        deleteNativeAccount = { server -> NuvioApi.request("DELETE", "/v1/auth/me", server = server) },
        wipeLocalAccount = { LocalAccountDataCleaner.wipe() },
        cancelDeviceLink = { DeviceLinkAuthRepository.cancel() },
        text = { message ->
            getString(when (message) {
                AccountMessage.SignedOut -> Res.string.auth_notice_signed_out
                AccountMessage.SignUpFailed -> Res.string.auth_sign_up_failed
                AccountMessage.SignInFailed -> Res.string.auth_sign_in_failed
                AccountMessage.SignOutFailed -> Res.string.auth_sign_out_failed
                AccountMessage.DeletionFailed -> Res.string.auth_account_deletion_failed
            })
        },
        userFacingError = { it.safeAuthErrorDescription() },
        report = { error, message -> log.w(error) { message } },
    )

    val state: StateFlow<AuthState> = account.state
    val error: StateFlow<String?> = account.error

    fun initialize() = account.initialize()
    fun reinitialize() = account.reinitialize()
    fun signInAnonymously() = account.signInAnonymously()
    suspend fun signUpWithEmail(email: String, password: String) =
        account.authenticateEmail(Credentials.Email(email, password, register = true))
    suspend fun signInWithEmail(email: String, password: String) =
        account.authenticateEmail(Credentials.Email(email, password))
    internal suspend fun authenticateNuvio(server: ServerConfiguration, credentials: Credentials) =
        account.authenticateNuvio(server, credentials)
    internal suspend fun onNuvioSessionExpired(server: ServerConfiguration) = account.onNuvioSessionExpired(server)
    suspend fun signOut() = account.signOut()
    suspend fun prepareForServerSwitch() = account.prepareForServerSwitch()
    suspend fun signOutIfSessionInvalid(error: Throwable, source: String) =
        account.signOutIfSessionInvalid(error, source)
    suspend fun deleteAccount() = account.deleteAccount()
    fun clearError() = account.clearError()

    private fun Throwable.safeAuthErrorDescription(): String? =
        findCause<NuvioApiException>()?.message?.trim()?.takeIf { it.isNotEmpty() }
            ?: findCause<AuthRestException>()
                ?.errorDescription
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: findCause<RestException>()
                ?.description
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
}

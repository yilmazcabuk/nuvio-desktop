package com.nuvio.app.features.membership

import com.nuvio.app.core.auth.AuthState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Serializes account resets with synchronous access cache reads and writes. */
interface MemberAccessLock {
    fun <T> locked(action: () -> T): T
}

class VerifyMemberAccess(
    private val lock: MemberAccessLock,
    private val currentAuth: () -> AuthState,
    private val loadCached: (String) -> MemberAccess?,
    private val fetch: suspend () -> MemberAccess,
    private val save: (String, MemberAccess) -> Unit,
    private val warmAssets: (MemberAccess) -> Unit,
    private val now: () -> Long,
    private val onFailure: (Exception) -> Unit,
) {
    private val _access = MutableStateFlow(MemberAccess.None)
    val access: StateFlow<MemberAccess> = _access.asStateFlow()
    private val _verifiedAccess = MutableStateFlow<MemberAccess?>(null)
    val verifiedAccess: StateFlow<MemberAccess?> = _verifiedAccess.asStateFlow()
    private var verifiedUserId: String? = null
    private var verifiedAtMs = 0L

    private var generation = 0L
    private data class Request(val userId: String, val generation: Long)

    fun isStale(auth: AuthState): Boolean = lock.locked {
        auth is AuthState.Authenticated && !auth.isAnonymous &&
            (verifiedUserId != auth.userId || now() - verifiedAtMs >= VERIFICATION_INTERVAL_MS)
    }

    fun clear(clearCache: () -> Unit = {}) = lock.locked {
        generation++
        resetAccess()
        clearCache()
    }

    private fun resetAccess() {
        _access.value = MemberAccess.None
        invalidateVerification()
    }

    private fun invalidateVerification() {
        _verifiedAccess.value = null
        verifiedUserId = null
        verifiedAtMs = 0L
    }

    private fun currentUserId(): String? =
        (currentAuth() as? AuthState.Authenticated)?.takeUnless { it.isAnonymous }?.userId

    fun restore() {
        restoreCurrentAccount()
    }

    private fun restoreCurrentAccount(): Request? = lock.locked {
        generation++
        val userId = currentUserId()
        if (userId == null) {
            resetAccess()
            return@locked null
        }
        if (userId != verifiedUserId) invalidateVerification()
        val cached = loadCached(userId) ?: MemberAccess.None
        _access.value = cached
        warmAssets(cached)
        Request(userId, generation)
    }

    private fun validateRequest(request: Request): Boolean {
        if (request.generation != generation) return false
        if (request.userId == currentUserId()) return true
        resetAccess()
        return false
    }

    suspend fun load() {
        val request = restoreCurrentAccount() ?: return
        val remote = fetchWithRetry(request) ?: return
        val context = currentCoroutineContext()
        lock.locked {
            context.ensureActive()
            if (!validateRequest(request)) return@locked
            save(request.userId, remote)
            verifiedUserId = request.userId
            verifiedAtMs = now()
            _access.value = remote
            _verifiedAccess.value = remote
            warmAssets(remote)
        }
    }

    private suspend fun fetchWithRetry(request: Request): MemberAccess? {
        repeat(RetryDelaysMs.size + 1) { attempt ->
            if (!lock.locked { validateRequest(request) }) return null
            try {
                return fetch()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!lock.locked { validateRequest(request) }) return null
                if (attempt == RetryDelaysMs.size) {
                    onFailure(error)
                    return null
                }
                delay(RetryDelaysMs[attempt])
            }
        }
        return null
    }

    companion object {
        const val VERIFICATION_INTERVAL_MS = 15L * 60L * 1_000L
        private val RetryDelaysMs = listOf(1_000L, 2_000L, 4_000L)
    }
}

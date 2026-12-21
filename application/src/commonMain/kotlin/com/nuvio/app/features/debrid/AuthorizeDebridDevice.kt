package com.nuvio.app.features.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

// These types carry secrets. Keep them out of generated data class string representations.
class DebridDeviceAuthorization(
    val providerId: String,
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val friendlyVerificationUrl: String,
    val intervalSeconds: Int,
    val expiresAt: String?,
)

sealed interface DebridDeviceAuthorizationTokenResult {
    class Authorized(val accessToken: String) : DebridDeviceAuthorizationTokenResult
    data object Pending : DebridDeviceAuthorizationTokenResult
    data object Expired : DebridDeviceAuthorizationTokenResult
    data object Unsupported : DebridDeviceAuthorizationTokenResult
    data class Failed(val message: String?) : DebridDeviceAuthorizationTokenResult
}

class DebridConfigurationMissing : IllegalStateException("Missing provider configuration")

class AuthorizeDebridDevice(
    private val time: TimeSource,
    private val load: (String) -> DebridDeviceAuthorization?,
    private val save: (DebridDeviceAuthorization) -> Unit,
    private val clear: (String) -> Unit,
    private val start: suspend (String) -> DebridDeviceAuthorization?,
    private val redeem: suspend (String, String) -> DebridDeviceAuthorizationTokenResult,
) {
    fun reset(providerId: String) = clear(providerId)

    suspend fun authorize(
        providerId: String,
        restart: Boolean,
        onWaiting: (DebridDeviceAuthorization, Boolean) -> Unit,
    ): DebridDeviceAuthorizationTokenResult {
        if (restart) clear(providerId)
        val restored = if (restart) null else load(providerId)?.takeIf { it.providerId == providerId }
        val session = restored ?: start(providerId)?.also {
            currentCoroutineContext().ensureActive()
            save(it)
        } ?: return DebridDeviceAuthorizationTokenResult.Unsupported

        // Backgrounding the app during approval can interrupt a poll. Retry transport
        // errors until the watchdog expires, while honoring explicit expiry immediately.
        val deadline = time.markNow() + 15.minutes
        while (true) {
            onWaiting(session, false)
            delay(session.intervalSeconds.coerceAtLeast(1) * 1_000L)
            onWaiting(session, true)
            val result = try {
                redeem(providerId, session.deviceCode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (deadline.hasPassedNow()) DebridDeviceAuthorizationTokenResult.Failed(null)
                else DebridDeviceAuthorizationTokenResult.Pending
            }
            currentCoroutineContext().ensureActive()
            if (result == DebridDeviceAuthorizationTokenResult.Pending) continue
            clear(providerId)
            return result
        }
    }
}

class ValidateDebridKey(private val validate: suspend (String, String) -> Boolean) {
    suspend operator fun invoke(providerId: String, value: String): String? {
        val key = value.trim().takeIf { it.isNotBlank() } ?: return null
        return try {
            key.takeIf { validate(providerId, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

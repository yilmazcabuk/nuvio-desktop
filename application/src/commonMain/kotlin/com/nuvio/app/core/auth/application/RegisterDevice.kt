package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val REGISTRATION_INTERVAL = 15.minutes

class RegisterDevice(
    private val auth: () -> AuthState,
    private val registeredAtSignIn: () -> Boolean,
    private val markNow: () -> TimeMark,
    private val register: suspend () -> Unit,
    private val onFailure: (Throwable) -> Unit,
) {
    private val registrationMutex = Mutex()
    private var lastRegistration: TimeMark? = null

    suspend fun registerIfAuthenticated(force: Boolean = false): Boolean {
        val authState = auth() as? AuthState.Authenticated ?: return false
        if (authState.isAnonymous) return false
        // Native authentication registers this device when it creates the session.
        if (registeredAtSignIn()) return true

        return registrationMutex.withLock {
            if (!force && lastRegistration?.elapsedNow()?.let { it < REGISTRATION_INTERVAL } == true) {
                return@withLock true
            }

            try {
                register()
                lastRegistration = markNow()
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                onFailure(error)
                false
            }
        }
    }
}

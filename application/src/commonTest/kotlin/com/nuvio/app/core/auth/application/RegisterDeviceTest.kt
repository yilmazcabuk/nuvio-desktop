package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class RegisterDeviceTest {
    @Test
    fun onlyAuthenticatedLegacyUsersRegisterAndExpireAfterFifteenMinutes() = runTest {
        val clock = TestTimeSource()
        var auth: AuthState = AuthState.Loading
        var registeredAtSignIn = true
        var count = 0
        val registration = RegisterDevice({ auth }, { registeredAtSignIn }, clock::markNow, { count++ }, { throw it })
        assertFalse(registration.registerIfAuthenticated())
        auth = AuthState.Authenticated("guest", null, true)
        assertFalse(registration.registerIfAuthenticated(force = true))
        auth = AuthState.Authenticated("user", null, false)
        assertTrue(registration.registerIfAuthenticated())
        assertEquals(0, count)
        registeredAtSignIn = false
        assertTrue(registration.registerIfAuthenticated())
        clock += 14.minutes
        assertTrue(registration.registerIfAuthenticated())
        assertEquals(1, count)
        clock += 1.minutes
        assertTrue(registration.registerIfAuthenticated())
        assertTrue(registration.registerIfAuthenticated(force = true))
        assertEquals(3, count)
    }

    @Test
    fun cancelledOrFailedCallsDoNotStartTheCooldown() = runTest {
        var attempts = 0
        var failures = 0
        val registration = RegisterDevice(
            auth = { AuthState.Authenticated("user", null, false) },
            registeredAtSignIn = { false },
            markNow = TestTimeSource()::markNow,
            register = {
                when (++attempts) {
                    1 -> throw CancellationException()
                    2 -> error("offline")
                }
            },
            onFailure = { failures++ },
        )
        assertFailsWith<CancellationException> { registration.registerIfAuthenticated() }
        assertFalse(registration.registerIfAuthenticated())
        assertTrue(registration.registerIfAuthenticated())
        assertEquals(1, failures)
    }
}

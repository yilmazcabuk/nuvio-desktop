package com.nuvio.app.features.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class AuthorizeDebridDeviceTest {
    private val time = TestTimeSource()
    private val session = DebridDeviceAuthorization("one", "code", "user", "url", "link", 0, null)
    private var stored: DebridDeviceAuthorization? = session
    private var starts = 0

    private fun authorize(redeem: suspend () -> DebridDeviceAuthorizationTokenResult) = AuthorizeDebridDevice(
        time = time,
        load = { stored },
        save = { stored = it },
        clear = { stored = null },
        start = {
            starts++
            session
        },
        redeem = { _, _ -> redeem() },
    )

    @Test
    fun restoresAndRetriesTransientFailuresUntilApproval() = runTest {
        var polls = 0
        val states = mutableListOf<Boolean>()
        val action = authorize {
            when (++polls) {
                1 -> error("offline")
                2 -> DebridDeviceAuthorizationTokenResult.Pending
                else -> DebridDeviceAuthorizationTokenResult.Authorized("token")
            }
        }
        val result = action.authorize("one", restart = false) { _, polling -> states += polling }
        assertEquals("token", assertIs<DebridDeviceAuthorizationTokenResult.Authorized>(result).accessToken)
        assertEquals(0, starts)
        assertEquals(listOf(false, true, false, true, false, true), states)
        assertNull(stored)
    }

    @Test
    fun restartClearsExpiredStateButCancellationLeavesNewCodeAvailable() = runTest {
        val action = authorize { throw CancellationException() }
        assertFailsWith<CancellationException> { action.authorize("one", true) { _, _ -> } }
        assertEquals(1, starts)
        assertEquals(session, stored)
        val expired = authorize { DebridDeviceAuthorizationTokenResult.Expired }
        assertEquals(DebridDeviceAuthorizationTokenResult.Expired, expired.authorize("one", false) { _, _ -> })
        assertNull(stored)
    }

    @Test
    fun offlineWatchdogEndsAnUnreachableSession() = runTest {
        val action = authorize {
            time += 16.minutes
            error("offline")
        }
        assertIs<DebridDeviceAuthorizationTokenResult.Failed>(action.authorize("one", false) { _, _ -> })
        assertNull(stored)
    }

    @Test
    fun keyValidationRejectsBlankAndPropagatesCancellation() = runTest {
        val validate = ValidateDebridKey { _, key ->
            if (key == "cancel") throw CancellationException()
            key == "valid"
        }
        assertEquals("valid", validate("one", " valid "))
        assertNull(validate("one", " "))
        assertFailsWith<CancellationException> { validate("one", "cancel") }
    }
}

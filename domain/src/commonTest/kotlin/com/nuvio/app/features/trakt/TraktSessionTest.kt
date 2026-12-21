package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktSessionTest {

    @Test
    fun `HTTP 400 permanently invalidates a rejected refresh token`() {
        assertEquals(
            TraktTokenRefreshResponseAction.INVALIDATE,
            traktTokenRefreshResponseAction(400),
        )
    }

    @Test
    fun `successful token responses are accepted`() {
        assertEquals(
            TraktTokenRefreshResponseAction.ACCEPT,
            traktTokenRefreshResponseAction(200),
        )
        assertEquals(
            TraktTokenRefreshResponseAction.ACCEPT,
            traktTokenRefreshResponseAction(201),
        )
    }

    @Test
    fun `non-400 failures preserve credentials for a later attempt`() {
        listOf(401, 429, 500, 503).forEach { status ->
            assertEquals(
                TraktTokenRefreshResponseAction.TRANSIENT_FAILURE,
                traktTokenRefreshResponseAction(status),
            )
        }
    }

    @Test
    fun expiresTokensOneMinuteEarlyAndTreatsMissingMetadataAsExpired() {
        val state = TraktSession(createdAt = 10, expiresIn = 120)
        assertEquals(130_000L, state.tokenExpiresAtMillis)
        assertFalse(state.needsRefresh(69_999L))
        assertTrue(state.needsRefresh(70_000L))
        assertTrue(state.copy(createdAt = null).needsRefresh(0L))
        assertTrue(state.copy(expiresIn = null).needsRefresh(0L))
    }

    @Test
    fun deviceStatusCodesKeepPendingSlowdownAndTerminalOutcomesDistinct() {
        assertEquals(TraktDeviceTokenResult.Pending, traktDeviceOutcome(400, null, null))
        assertEquals(TraktDeviceTokenResult.Expired, traktDeviceOutcome(410, null, null))
        assertEquals(TraktDeviceTokenResult.Denied, traktDeviceOutcome(418, null, null))
        assertEquals(TraktDeviceTokenResult.SlowDown, traktDeviceOutcome(429, null, null))
        assertEquals(TraktDeviceTokenResult.Failed("offline"), traktDeviceOutcome(503, null, "offline"))
    }
}

package com.nuvio.app.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendRetryPolicyTest {
    @Test
    fun `retry delay uses bounded fallback and adds jitter`() {
        assertEquals(1_250L, retryDelayWithJitter(0, null, nowEpochMs = 0L, jitterMs = 250L))
        assertEquals(30_500L, retryDelayWithJitter(10, null, nowEpochMs = 0L, jitterMs = 500L))
        assertEquals(60_250L, retryDelayWithJitter(0, "60", nowEpochMs = 0L, jitterMs = 250L))
    }

    @Test
    fun `automatic retries are limited to reads`() {
        assertTrue(isSafeBackendRetryRequest("GET", "/rest/v1/plugins"))
        assertTrue(isSafeBackendRetryRequest("POST", "/rest/v1/rpc/sync_pull_library_delta"))
        assertTrue(isSafeBackendRetryRequest("POST", "/rest/v1/rpc/get_my_member_access"))
        assertFalse(isSafeBackendRetryRequest("POST", "/rest/v1/rpc/sync_push_watch_progress"))
        assertFalse(isSafeBackendRetryRequest("POST", "/rest/v1/rpc/verify_profile_pin"))
        assertFalse(isSafeBackendRetryRequest("DELETE", "/rest/v1/library"))
    }

    @Test
    fun `cooldown uses retry after for service unavailable responses`() {
        assertTrue(shouldApplyBackendCooldown(429, null))
        assertTrue(shouldApplyBackendCooldown(503, "10"))
        assertFalse(shouldApplyBackendCooldown(503, null))
        assertFalse(shouldApplyBackendCooldown(500, "10"))
    }

    @Test
    fun negativeOrVeryLargeDelaysCannotOverflow() {
        assertEquals(0L, retryAfterDelay("-1", 0L))
        assertEquals(Long.MAX_VALUE, retryDelayWithJitter(5, Long.MAX_VALUE.toString(), 0L, 1_000L))
        assertEquals(100L, retryAfterDelay("date", 500L) { 600L })
        assertEquals(0L, retryAfterDelay("past", 500L) { 300L })
        assertEquals(1_000L, retryAfterDelay("bad", 500L) { error("invalid date") })
    }
}

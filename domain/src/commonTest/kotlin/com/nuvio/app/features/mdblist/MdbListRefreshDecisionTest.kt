package com.nuvio.app.features.mdblist

import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MdbListRefreshDecisionTest {
    @Test
    fun onlyTheProviderRetryDeadlineCanBlockManualRefresh() {
        fun allowed(target: MdbListRefreshTarget, manual: Boolean, now: Long, retryAt: Long? = null) =
            shouldRefreshMdbList(
                target = target,
                intent = if (manual) TrackingRefreshIntent.USER_INITIATED else TrackingRefreshIntent.AUTOMATIC,
                now = now,
                retryAt = retryAt,
                failed = true,
                attemptedAt = 0,
                invalidated = false,
                checkedAt = 0,
            )
        for (target in MdbListRefreshTarget.entries) {
            assertFalse(allowed(target, true, 1, retryAt = 10))
            assertTrue(allowed(target, true, 10, retryAt = 10))
            assertFalse(allowed(target, false, 59_999))
        }
        assertTrue(allowed(MdbListRefreshTarget.PROGRESS, false, 60_000))
        assertFalse(allowed(MdbListRefreshTarget.LIBRARY, false, 60_000))
        assertTrue(allowed(MdbListRefreshTarget.LIBRARY, false, 900_000))
    }
}

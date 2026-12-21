package com.nuvio.app.features.notifications

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EpisodeNotificationSchedulerTest {
    @Test
    fun retriesFailedScheduleAndClearsAfterPermissionLoss() = runTest {
        var granted = true
        var attempts = 0
        var cancellations = 0
        val scheduler = EpisodeNotificationScheduler(
            enabled = { true },
            authorized = { granted },
            upcoming = { listOf("episode") },
            schedule = { ++attempts > 1 },
            cancel = { cancellations++ },
        )
        repeat(3) { scheduler.refresh() }
        assertEquals(2, attempts)
        granted = false
        assertEquals(NotificationAuthorization(true, false), scheduler.refresh())
        assertEquals(1, cancellations)
        granted = true
        scheduler.refresh()
        assertEquals(3, attempts)
    }
}

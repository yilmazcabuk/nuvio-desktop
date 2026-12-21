package com.nuvio.app.features.calendar

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncCalendarTest {
    @Test
    fun failedUploadRemainsPendingUntilTheNextSuccessfulRefresh() = runTest {
        var snapshot = CalendarSnapshot()
        val events = mutableListOf<String>()
        val target = CalendarTarget("show", "series", "Show", null, null, null)
        var offline = true
        val sync = SyncCalendar(
            currentScope = { CalendarScope(5, account = true) },
            targets = { listOf(target) },
            ensureLoaded = { snapshot },
            save = { profile, updated ->
                assertEquals(5, profile)
                snapshot = updated
            },
            pull = { _, _ -> events += "pull"; emptyList() },
            push = { _, series ->
                events += "push"
                assertEquals(listOf(target.contentId), series.map { it.contentId })
                if (offline) error("offline")
            },
            refreshSchedules = RefreshCalendarSchedules {
                events += "fetch"
                EpisodeScheduleResult.Found(EpisodeSchedule(null, null, null, null, emptyList()))
            },
            releaseTime = { null },
            nowMs = { 100L },
            onRefreshing = {},
            onSyncFailure = { action, _ -> events += "failed $action" },
        )
        sync.refresh(null)
        assertEquals(setOf("show"), snapshot.pending)
        offline = false
        sync.refresh(null)
        assertTrue(snapshot.pending.isEmpty())
        assertEquals(listOf("pull", "fetch", "push", "failed push", "pull", "push"), events)
    }
}

package com.nuvio.app.features.notifications

import com.nuvio.app.features.calendar.CalendarEpisode
import com.nuvio.app.features.calendar.CalendarSeries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PlanReleaseNotificationsTest {
    @Test
    fun skipsUnknownAndOldDatesAndUsesLocalReleaseDayAndProfile() {
        val show = CalendarSeries(
            "abc", "series", poster = "poster", fetchedAt = 0, nextRefreshAt = 0,
            episodes = listOf(
                CalendarEpisode("past", 1, 1, released = "2026-04-08"),
                CalendarEpisode("today", 1, 2, released = "2026-04-10T01:30Z", thumbnail = "still"),
                CalendarEpisode("unknown", 1, 3, released = ""),
            ),
        )
        fun plan(profile: Int) = planReleaseNotifications(listOf(show), profile, "2026-04-09") {
            when (it) {
                "2026-04-10T01:30Z" -> "2026-04-09"
                "" -> null
                else -> it
            }
        }.single()
        val alert = plan(1)
        assertEquals("today", alert.episode.episodeId)
        assertEquals("abc", alert.episode.showName)
        assertEquals("still", alert.episode.backdrop)
        assertEquals("2026-04-09", alert.episode.releaseDateIso)
        assertNotEquals(alert.id, plan(2).id)
    }
}

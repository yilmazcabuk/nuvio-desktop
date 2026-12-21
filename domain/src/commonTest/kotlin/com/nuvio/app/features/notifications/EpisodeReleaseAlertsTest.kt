package com.nuvio.app.features.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class EpisodeReleaseAlertsTest {
    @Test
    fun includesTodayAndOrdersUpcomingEpisodesWithProfileScopedIds() {
        fun episode(date: String) = ReleaseEpisode("TV", "id", "show", "", 1, 2, null, date, null)
        val releases = sequenceOf(episode("2030-01-03"), episode("2030-01-01"), episode("2030-01-02"))
        val alerts = upcomingEpisodeAlerts(2, "2030-01-02", releases)
        assertEquals(listOf("2030-01-02", "2030-01-03"), alerts.map { it.episode.releaseDateIso })
        assertEquals(buildEpisodeReleaseNotificationId(2, "series", "id", "", "2030-01-02"), alerts.first().id)
        assertNotEquals(alerts.first().id, upcomingEpisodeAlerts(3, "2030-01-02", releases).first().id)
    }
}

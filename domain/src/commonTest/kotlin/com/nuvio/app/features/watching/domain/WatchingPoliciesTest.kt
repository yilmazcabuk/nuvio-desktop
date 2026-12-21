package com.nuvio.app.features.watching.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WatchingPoliciesTest {
    private val show = WatchingContentRef(type = "series", id = "show")

    @Test
    fun continueWatchingExcludesCloudAndFutureNextUpButKeepsActivePlayback() {
        val context = testReleaseContext("2026-06-15")
        assertFalse(canMarkContinueWatching(true, false, null, context))
        assertFalse(canMarkContinueWatching(false, true, "2026-06-16", context))
        assertTrue(canMarkContinueWatching(false, false, "2026-06-16", context))
        assertTrue(canMarkContinueWatching(false, true, "2026-06-15", context))
    }

    @Test
    fun isReleasedByUsesExactInstantForZonedTimestamps() {
        val exactEpochMs = 1_768_489_200_000L // 2026-01-15T15:00:00Z

        assertFalse(
            isReleasedBy(
                releaseContext = testReleaseContext("2026-01-15", exactEpochMs - 1L),
                releasedDate = "2026-01-15T15:00:00Z",
            ),
        )
        assertTrue(
            isReleasedBy(
                releaseContext = testReleaseContext("2026-01-15", exactEpochMs),
                releasedDate = "2026-01-15T15:00:00Z",
            ),
        )
    }

    @Test
    fun isReleasedByTreatsDateOnlyValueAsUtcMidnight() {
        val utcMidnightEpochMs = 1_768_435_200_000L // 2026-01-15T00:00:00Z

        assertFalse(
            isReleasedBy(
                releaseContext = testReleaseContext("2026-01-14", utcMidnightEpochMs - 1L),
                releasedDate = "2026-01-15",
            ),
        )
        assertTrue(
            isReleasedBy(
                releaseContext = testReleaseContext("2026-01-14", utcMidnightEpochMs),
                releasedDate = "2026-01-15",
            ),
        )
    }

    @Test
    fun hasWatchedAllMainSeasonEpisodes_ignores_specials() {
        val episodes = listOf(
            WatchingReleasedEpisode(videoId = "special", seasonNumber = 0, episodeNumber = 1, releasedDate = "2026-03-01"),
            WatchingReleasedEpisode(videoId = "ep1", seasonNumber = 1, episodeNumber = 1, releasedDate = "2026-03-08"),
            WatchingReleasedEpisode(videoId = "ep2", seasonNumber = 1, episodeNumber = 2, releasedDate = "2026-03-15"),
        )

        val result = hasWatchedAllMainSeasonEpisodes(
            episodes = episodes,
            releaseContext = testReleaseContext("2026-03-30"),
            isEpisodeWatched = { episode -> episode.seasonNumber == 1 },
        )

        assertTrue(result)
    }

    @Test
    fun hasWatchedAllMainSeasonEpisodes_ignores_explicitly_unavailable_episodes() {
        val episodes = listOf(
            WatchingReleasedEpisode(videoId = "ep1", seasonNumber = 1, episodeNumber = 1, releasedDate = "2026-03-01"),
            WatchingReleasedEpisode(videoId = "phantom", seasonNumber = 3, episodeNumber = 1, releasedDate = null, available = false),
        )

        assertEquals(
            listOf("ep1"),
            releasedMainSeasonEpisodes(
                episodes = episodes,
                releaseContext = testReleaseContext("2026-07-05"),
            ).map(WatchingReleasedEpisode::videoId),
        )

        val result = hasWatchedAllMainSeasonEpisodes(
            episodes = episodes,
            releaseContext = testReleaseContext("2026-07-05"),
            isEpisodeWatched = { episode -> episode.videoId == "ep1" },
        )

        assertTrue(result)
    }

    @Test
    fun shouldSurfaceNextEpisode_allows_dated_unavailable_upcoming_episode_only_when_enabled() {
        assertTrue(
            shouldSurfaceNextEpisode(
                watchedSeasonNumber = 1,
                candidateSeasonNumber = 1,
                releaseContext = testReleaseContext("2026-07-05"),
                releasedDate = "2026-07-12",
                showUnairedNextUp = true,
                available = false,
            ),
        )
        assertFalse(
            shouldSurfaceNextEpisode(
                watchedSeasonNumber = 1,
                candidateSeasonNumber = 1,
                releaseContext = testReleaseContext("2026-07-05"),
                releasedDate = "2026-07-12",
                showUnairedNextUp = false,
                available = false,
            ),
        )
    }

    @Test
    fun shouldSurfaceNextEpisode_keeps_dated_unavailable_episode_visible_on_release_day() {
        assertTrue(
            shouldSurfaceNextEpisode(
                watchedSeasonNumber = 1,
                candidateSeasonNumber = 1,
                releaseContext = testReleaseContext("2026-07-12"),
                releasedDate = "2026-07-12T20:00:00",
                showUnairedNextUp = true,
                available = false,
            ),
        )
    }

    @Test
    fun shouldSurfaceNextEpisode_keeps_unavailable_phantom_episode_hidden() {
        assertFalse(
            shouldSurfaceNextEpisode(
                watchedSeasonNumber = 1,
                candidateSeasonNumber = 3,
                releaseContext = testReleaseContext("2026-07-05"),
                releasedDate = null,
                showUnairedNextUp = true,
                available = false,
            ),
        )
    }

    @Test
    fun latestCompletedSeriesEpisode_prefers_newer_manual_watch_marker() {
        val latestCompleted = latestCompletedSeriesEpisode(
            content = show,
            progressRecords = listOf(
                WatchingProgressRecord(
                    content = show,
                    videoId = "show:1:2",
                    seasonNumber = 1,
                    episodeNumber = 2,
                    lastUpdatedEpochMs = 100L,
                    isCompleted = true,
                ),
            ),
            watchedRecords = listOf(
                WatchingWatchedRecord(
                    content = show,
                    seasonNumber = 1,
                    episodeNumber = 3,
                    markedAtEpochMs = 200L,
                ),
            ),
        )

        assertNotNull(latestCompleted)
        assertEquals(1, latestCompleted.seasonNumber)
        assertEquals(3, latestCompleted.episodeNumber)
        assertEquals(200L, latestCompleted.markedAtEpochMs)
    }

    @Test
    fun latestCompletedSeriesEpisode_prefers_newer_progress_marker() {
        val latestCompleted = latestCompletedSeriesEpisode(
            content = show,
            progressRecords = listOf(
                WatchingProgressRecord(
                    content = show,
                    videoId = "show:1:3",
                    seasonNumber = 1,
                    episodeNumber = 3,
                    lastUpdatedEpochMs = 300L,
                    isCompleted = true,
                ),
            ),
            watchedRecords = listOf(
                WatchingWatchedRecord(
                    content = show,
                    seasonNumber = 1,
                    episodeNumber = 2,
                    markedAtEpochMs = 200L,
                ),
            ),
        )

        assertNotNull(latestCompleted)
        assertEquals(1, latestCompleted.seasonNumber)
        assertEquals(3, latestCompleted.episodeNumber)
        assertEquals(300L, latestCompleted.markedAtEpochMs)
    }

    @Test
    fun latestCompletedSeriesEpisode_picks_furthest_episode_even_with_older_timestamp() {
        val latestCompleted = latestCompletedSeriesEpisode(
            content = show,
            progressRecords = listOf(
                WatchingProgressRecord(
                    content = show,
                    videoId = "show:1:5",
                    seasonNumber = 1,
                    episodeNumber = 5,
                    lastUpdatedEpochMs = 100L,
                    isCompleted = true,
                ),
                WatchingProgressRecord(
                    content = show,
                    videoId = "show:1:1",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    lastUpdatedEpochMs = 600L,
                    isCompleted = true,
                ),
            ),
            watchedRecords = emptyList(),
        )

        assertNotNull(latestCompleted)
        assertEquals(1, latestCompleted.seasonNumber)
        assertEquals(5, latestCompleted.episodeNumber)
    }

    @Test
    fun latestCompletedSeriesEpisode_picks_furthest_season_over_recent_rewatch() {
        val latestCompleted = latestCompletedSeriesEpisode(
            content = show,
            progressRecords = listOf(
                WatchingProgressRecord(
                    content = show,
                    videoId = "show:2:3",
                    seasonNumber = 2,
                    episodeNumber = 3,
                    lastUpdatedEpochMs = 200L,
                    isCompleted = true,
                ),
            ),
            watchedRecords = listOf(
                WatchingWatchedRecord(
                    content = show,
                    seasonNumber = 1,
                    episodeNumber = 1,
                    markedAtEpochMs = 500L,
                ),
            ),
        )

        assertNotNull(latestCompleted)
        assertEquals(2, latestCompleted.seasonNumber)
        assertEquals(3, latestCompleted.episodeNumber)
    }
}

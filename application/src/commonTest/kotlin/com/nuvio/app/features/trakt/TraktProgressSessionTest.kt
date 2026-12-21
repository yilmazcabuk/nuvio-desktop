package com.nuvio.app.features.trakt

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktProgressSessionTest {
    private val media = TraktProgressMedia(TraktIds(imdb = "tt42"), "Show")
    private val clip = TraktPlayback(4, 35f, "100", null, media, TraktProgressEpisode(1, 2, null, null))
    private val projection = TraktProgressProjection({ 5_000_000L }, String::toLongOrNull)

    private inner class Source : TraktProgressSource {
        var historyAvailable = true
        var playbackError: Throwable? = null
        var episodes = listOf(clip)
        var historyPages = 0
        var requestedPath: String? = null
        var searches = 0
        var pendingSeasons: CompletableDeferred<List<TraktWatchedSeason>>? = null
        val deleted = mutableListOf<Long>()
        override suspend fun activity() = TraktActivity(null, null, null, null)
        override suspend fun playback(episodes: Boolean): List<TraktPlayback> {
            playbackError?.let { throw it }
            return if (episodes) this.episodes.filter { it.id !in deleted } else emptyList()
        }
        override suspend fun deletePlayback(id: Long) { deleted += id }
        override suspend fun hiddenShows() = listOf(TraktIds(imdb = "tt42"))
        override suspend fun watchedShows() = emptyList<TraktWatchedShow>()
        override suspend fun episodeHistory(maxPages: Int, cutoffMs: Long?): List<WatchProgressEntry>? {
            historyPages = maxPages
            return if (historyAvailable) emptyList() else null
        }
        override suspend fun movieHistory(cutoffMs: Long?) = emptyList<WatchProgressEntry>()
        override suspend fun watchedSeasons(pathId: String): List<TraktWatchedSeason> {
            requestedPath = pathId
            return pendingSeasons?.await() ?: emptyList()
        }
        override suspend fun searchShow(tmdbId: Int): TraktIds {
            searches++
            return TraktIds(trakt = 32, slug = "slug")
        }
    }

    private fun TestScope.session(source: Source, meta: MetaDetails? = null) = TraktProgressSession(
        scope = backgroundScope,
        now = { 5_000_000L },
        projection = projection,
        authorizedSource = { source },
        isAuthenticated = { true },
        progressEnabled = { false },
        historyDays = { TRAKT_CONTINUE_WATCHING_DAYS_CAP_ALL },
        useFurthest = { false },
        tmdbToImdb = { _, _ -> null },
        fetchMeta = { _, _ -> meta },
        resolveEpisode = { _, _, _, _ -> EpisodeMappingEntry(2, 1) },
        loadError = { "load failed" },
        warn = {},
    )

    @Test
    fun publishesPlaybackBeforeHistoryAndRetainsItOnFailure() = runTest {
        val source = Source().apply { historyAvailable = false }
        val session = session(source)
        session.refreshNow()
        assertFalse(session.state.value.hasLoadedRemoteProgress)
        val first = session.state.value.entries.single()
        assertEquals("tt42", first.parentMetaId)
        source.historyAvailable = true
        session.refreshNow()
        assertTrue(session.state.value.hasLoadedRemoteProgress)
        assertEquals(20, source.historyPages)
        assertTrue(session.isShowHiddenFromProgress("tt42"))
        source.playbackError = IllegalStateException()
        session.refreshNow()
        assertEquals(first, session.state.value.entries.single())
        assertEquals("load failed", session.state.value.errorMessage)
    }

    @Test
    fun optimisticUpdatesAndRemovalRespectEpisodeScopeAndProfileReset() = runTest {
        val source = Source()
        val session = session(source)
        session.refreshNow()
        val current = session.state.value.entries.single()
        session.applyOptimisticProgress(current.copy(progressPercent = 70f, lastUpdatedEpochMs = 200L))
        assertEquals(70f, session.state.value.entries.single().progressPercent)
        session.removeProgress("tt42", 1, null)
        assertTrue(source.deleted.isEmpty())
        session.removeProgress("tt42", 1, 2)
        assertEquals(listOf(4L), source.deleted)
        assertTrue(session.state.value.entries.isEmpty())
        session.onProfileChanged()
        assertFalse(session.isShowHiddenFromProgress("tt42"))
        assertFalse(session.state.value.hasLoadedRemoteProgress)
    }

    @Test
    fun fallsBackToShowSearchThenReusesFreshProgressUntilForced() = runTest {
        val source = Source()
        val session = session(source)
        session.refreshEpisodeProgress("tmdb:55")
        session.refreshEpisodeProgress("tmdb:55")
        assertEquals("slug", source.requestedPath)
        assertEquals(1, source.searches)
        session.refreshEpisodeProgress("tmdb:55", forceRefresh = true)
        assertEquals(2, source.searches)
    }

    @Test
    fun profileSwitchDiscardsLateEpisodeResponses() = runTest {
        val source = Source()
        val session = session(source)
        val reply = CompletableDeferred<List<TraktWatchedSeason>>()
        source.pendingSeasons = reply
        val fetch = async { session.refreshEpisodeProgress("tt42") }
        yield()
        assertEquals("tt42", source.requestedPath)
        session.onProfileChanged()
        reply.complete(emptyList())
        fetch.await()
        assertTrue(session.state.value.entries.isEmpty())
    }

    @Test
    fun remapsEpisodesWhenOnlyAddonNumberingIsAvailable() = runTest {
        val source = Source()
        val meta = MetaDetails(
            id = "tt42",
            type = "series",
            name = "Show",
            videos = listOf(MetaVideo(id = "v", title = "Episode", season = 2, episode = 1)),
        )
        val session = session(source, meta)
        session.refreshNow()
        testScheduler.runCurrent()
        val hydrated = session.state.value.entries.single()
        assertEquals("Episode", hydrated.episodeTitle)
        assertEquals(2, hydrated.seasonNumber)
        assertEquals(1, hydrated.episodeNumber)
    }

    @Test
    fun cancellationAbortsRemovalBeforeDeletingPlayback() = runTest {
        val source = Source().apply { playbackError = CancellationException() }
        val session = session(source)
        assertFailsWith<CancellationException> { session.removeProgress("tt42", 1, 2) }
        assertTrue(source.deleted.isEmpty())
    }
}

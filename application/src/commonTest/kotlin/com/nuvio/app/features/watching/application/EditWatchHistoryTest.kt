package com.nuvio.app.features.watching.application

import com.nuvio.app.features.watched.WatchedRecord
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditWatchHistoryTest {
    private data class Mark(
        override val id: String = "show",
        override val type: String = "series",
        override val season: Int? = null,
        override val episode: Int? = null,
        override val markedAtEpochMs: Long = 0,
    ) : WatchedRecord<Mark> {
        override fun normalizedMarkedAt() = this
    }

    private val show = Mark()
    private val pilot = WatchableEpisode(show.copy(season = 1, episode = 1), "show:1:1")
    private val events = mutableListOf<String>()
    private var watched = false
    private var details: SeriesWatchItems<Mark>? = SeriesWatchItems(show, listOf(pilot))

    private val history = object : WatchHistoryPort<Mark> {
        override fun toggle(item: Mark) { events += "toggle" }
        override fun isWatched(item: Mark) = false
        override fun isFullyWatched(item: Mark) = watched
        override fun setFullyWatched(item: Mark, watched: Boolean) { events += "fully $watched" }
        override fun setWatched(items: List<Mark>, watched: Boolean) { events += "mark ${items.size} $watched" }
        override fun clearProgress(parentId: String, playbackIds: List<String>) {
            events += "clear ${playbackIds.joinToString()}"
        }
        override fun recordCompletion(item: Mark, syncRemote: Boolean) { events += "completed $syncRemote" }
    }
    private val catalog = object : WatchSeriesPort<Mark, SeriesWatchItems<Mark>> {
        override suspend fun fetch(item: Mark) = details
        override fun releasedItems(metadata: SeriesWatchItems<Mark>) = metadata
        override fun reconcile(metadata: SeriesWatchItems<Mark>) { events += "reconcile" }
    }

    @Test
    fun posterChangesSeriesAndReleasedEpisodesAndClearsPlaybackInOrder() = runTest {
        val edit = EditWatchHistory(history, catalog, this)
        edit.togglePoster(show)
        assertEquals(listOf("mark 2 true", "fully true", "clear show:1:1"), events)

        watched = true
        events.clear()
        edit.togglePoster(show)
        assertEquals(listOf("mark 2 false", "clear show:1:1", "fully false"), events)
    }

    @Test
    fun missingMetadataAllowsClearingExistingMarkerOnly() = runTest {
        val edit = EditWatchHistory(history, catalog, this)
        details = null
        edit.togglePoster(show)
        assertTrue(events.isEmpty())
        watched = true
        edit.togglePoster(show)
        assertEquals(listOf("mark 1 false", "fully false"), events)
    }

    @Test
    fun movieToggleAndEpisodeBatchHaveDifferentSideEffects() = runTest {
        val edit = EditWatchHistory(history, catalog, this)
        edit.togglePoster(Mark(type = "movie"))
        edit.toggleEpisodes(requireNotNull(details), emptyList(), false)
        edit.toggleEpisodes(requireNotNull(details), listOf(pilot), true)
        assertEquals(listOf("toggle", "mark 1 false", "clear show:1:1", "reconcile"), events)
    }

    @Test
    fun playbackOnlyRefreshesSeriesForSyncedCompletedEpisodes() = runTest {
        val edit = EditWatchHistory(history, catalog, this)
        edit.onProgress(false, true) { error("incomplete") }
        edit.onProgress(true, false) { pilot.item }
        edit.onProgress(true, true) { Mark(type = "movie") }
        edit.onProgress(true, true) { pilot.item }
        yield()
        assertEquals(listOf("completed false", "completed true", "completed true", "reconcile"), events)
    }

    @Test
    fun markingContinueWatchingClearsResumeBeforeRefreshingSeries() = runTest {
        EditWatchHistory(history, catalog, this).markContinueWatching(pilot.item, pilot.playbackId)
        yield()
        assertEquals(listOf("mark 1 true", "clear show:1:1", "reconcile"), events)
    }
}

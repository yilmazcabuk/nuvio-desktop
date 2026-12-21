package com.nuvio.app.features.watching.application

import com.nuvio.app.core.media.isEpisodicType
import com.nuvio.app.features.watched.WatchedRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class WatchableEpisode<T>(val item: T, val playbackId: String)

data class SeriesWatchItems<T>(val series: T, val episodes: List<WatchableEpisode<T>>)

interface WatchHistoryPort<T> {
    fun toggle(item: T)
    fun isWatched(item: T): Boolean
    fun isFullyWatched(item: T): Boolean
    fun setFullyWatched(item: T, watched: Boolean)
    fun setWatched(items: List<T>, watched: Boolean)
    fun clearProgress(parentId: String, playbackIds: List<String>)
    fun recordCompletion(item: T, syncRemote: Boolean)
}

interface WatchSeriesPort<T, M : Any> {
    suspend fun fetch(item: T): M?
    fun releasedItems(metadata: M): SeriesWatchItems<T>
    fun reconcile(metadata: M)
}

class EditWatchHistory<T : WatchedRecord<T>, M : Any>(
    private val history: WatchHistoryPort<T>,
    private val series: WatchSeriesPort<T, M>,
    private val scope: CoroutineScope,
) {
    suspend fun togglePoster(item: T) {
        if (!item.type.isEpisodicType()) {
            history.toggle(item)
            return
        }

        val watched = history.isWatched(item) || history.isFullyWatched(item)
        val released = series.fetch(item)?.let(series::releasedItems)
        val marker = released?.series ?: item
        val episodes = released?.episodes.orEmpty()
        if (episodes.isEmpty()) {
            // An unavailable catalog can still have an old series marker to remove.
            if (watched) {
                history.setWatched(listOf(marker), false)
                history.setFullyWatched(marker, false)
            }
            return
        }

        history.setWatched(listOf(marker) + episodes.map { it.item }, !watched)
        if (!watched) history.setFullyWatched(marker, true)
        history.clearProgress(marker.id, episodes.map { it.playbackId })
        if (watched) history.setFullyWatched(marker, false)
    }

    fun toggleEpisodes(metadata: M, episodes: List<WatchableEpisode<T>>, currentlyWatched: Boolean) {
        if (episodes.isEmpty()) return
        history.setWatched(episodes.map { it.item }, !currentlyWatched)
        history.clearProgress(episodes.first().item.id, episodes.map { it.playbackId })
        series.reconcile(metadata)
    }

    fun onProgress(completed: Boolean, syncRemote: Boolean, toItem: () -> T) {
        if (!completed) return
        val item = toItem()
        history.recordCompletion(item, syncRemote)
        if (!syncRemote || item.season == null || item.episode == null) return
        scope.launch {
            val metadata = try {
                series.fetch(item)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                null
            }
            metadata?.let(series::reconcile)
        }
    }

    fun markContinueWatching(item: T, playbackId: String) {
        history.setWatched(listOf(item), true)
        history.clearProgress(item.id, listOf(playbackId))
        if (item.type.isEpisodicType()) {
            scope.launch { series.fetch(item)?.let(series::reconcile) }
        }
    }
}

package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.nextEpisodeAfter
import com.nuvio.app.features.shuffle.ManageEpisodeShuffle
import com.nuvio.app.features.shuffle.ShuffleSurface
import com.nuvio.app.features.shuffle.shuffleEpisodeProgress
import com.nuvio.app.features.shuffle.watchedShuffleEpisodes
import com.nuvio.app.features.watching.application.WatchStatus

interface ResumePromptStore {
    fun saveWasInPlayer(value: Boolean)
    fun saveLastPlayerVideoId(videoId: String?)
    fun loadWasInPlayer(): Boolean
    fun loadLastPlayerVideoId(): String?
}

class ManageResumePrompt(
    private val store: ResumePromptStore,
    private val progress: (String) -> WatchProgressEntry?,
    private val entries: () -> Collection<WatchProgressEntry>,
    private val fetch: suspend (String, String) -> MetaDetails?,
    private val shuffle: ManageEpisodeShuffle,
    private val watchedKeys: () -> Set<String>,
    private val watchStatus: WatchStatus,
    private val activeProfileId: () -> Int,
    private val releaseContext: () -> EpisodeReleaseContext,
    private val resume: (WatchProgressEntry) -> ContinueWatchingItem,
    private val nextUp: (WatchProgressEntry, MetaVideo) -> ContinueWatchingItem,
) {
    fun markPlayerEntered(videoId: String) {
        store.saveWasInPlayer(true)
        store.saveLastPlayerVideoId(videoId)
    }

    fun markPlayerExitedNormally() {
        store.saveWasInPlayer(false)
        store.saveLastPlayerVideoId(null)
    }

    suspend fun consumeResumePrompt(): ContinueWatchingItem? {
        val wasInPlayer = store.loadWasInPlayer()
        if (!wasInPlayer) return null

        val videoId = store.loadLastPlayerVideoId()
        markPlayerExitedNormally()
        if (videoId.isNullOrBlank()) return null
        val entry = progress(videoId) ?: return null
        if (entry.isResumable) return resume(entry)
        if (!entry.isEpisode) return null

        val meta = fetch(entry.parentMetaType, entry.parentMetaId) ?: return null
        shuffle.ensureLoaded()
        val settings = shuffle.uiState.value.settings(meta.id, meta.type)
        val nextEpisode = if (settings.enabled) {
            val keys = watchedKeys()
            shuffle.shuffle.select(
                activeProfileId(), meta.id, meta.videos, settings.includeWatched,
                watchedShuffleEpisodes(meta.id, meta.type, meta.videos, keys, watchStatus),
                shuffleEpisodeProgress(meta.id, entries()),
                ShuffleSurface.PLAYBACK, current = entry.seasonNumber!! to entry.episodeNumber!!,
            )
        } else meta.nextEpisodeAfter(entry.seasonNumber, entry.episodeNumber, releaseContext(), showUnairedNextUp = false)
        if (nextEpisode == null) return null

        return nextUp(entry, nextEpisode).let { item ->
            if (settings.enabled) item.copy(shufflePlayback = true, isReleaseAlert = false, isNewSeasonRelease = false)
            else item
        }
    }
}

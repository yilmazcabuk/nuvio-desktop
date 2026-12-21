package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.shuffle.EpisodeShuffleRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watching.application.WatchingState

object ResumePromptRepository {
    private val prompts = ManageResumePrompt(
        store = ResumePromptStorage,
        progress = { videoId ->
            WatchProgressRepository.ensureLoaded()
            WatchProgressRepository.progressForVideo(videoId)
        },
        entries = { WatchProgressRepository.uiState.value.entries },
        fetch = { type, id -> MetaDetailsRepository.fetch(type = type, id = id) },
        shuffle = EpisodeShuffleRepository,
        watchedKeys = {
            WatchedRepository.ensureLoaded()
            WatchedRepository.uiState.value.watchedKeys
        },
        watchStatus = WatchingState,
        activeProfileId = { ProfileRepository.activeProfileId },
        releaseContext = { episodeReleaseContext(CurrentDateProvider.todayIsoDate()) },
        resume = WatchProgressEntry::toContinueWatchingItem,
        nextUp = WatchProgressEntry::toUpNextContinueWatchingItem,
    )

    fun markPlayerEntered(videoId: String) = prompts.markPlayerEntered(videoId)
    fun markPlayerExitedNormally() = prompts.markPlayerExitedNormally()
    suspend fun consumeResumePrompt(): ContinueWatchingItem? = prompts.consumeResumePrompt()
}

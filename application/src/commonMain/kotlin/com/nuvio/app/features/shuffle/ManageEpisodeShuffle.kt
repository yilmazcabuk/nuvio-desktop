package com.nuvio.app.features.shuffle

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ManageEpisodeShuffle(
    val shuffle: EpisodeShuffle,
    private val activeProfile: () -> Int,
    private val load: (Int) -> EpisodeShuffleProfile?,
    private val store: (Int, EpisodeShuffleProfile) -> Unit,
) {
    private var loadedProfileId: Int? = null
    private val state = MutableStateFlow(EpisodeShuffleProfile())
    val uiState = state.asStateFlow()

    fun ensureLoaded() {
        if (loadedProfileId == activeProfile()) return
        onProfileChanged()
    }

    fun onProfileChanged() {
        loadedProfileId = activeProfile()
        state.value = readProfile(activeProfile())
    }

    fun readProfile(profileId: Int): EpisodeShuffleProfile = runCatching {
        load(profileId)
    }.getOrNull() ?: EpisodeShuffleProfile()

    fun setAvailable(available: Boolean): Boolean {
        ensureLoaded()
        return persist(state.value.copy(available = available), activeProfile())
    }

    fun save(contentId: String, settings: EpisodeShuffleSettings, profileId: Int): Boolean {
        if (contentId.isBlank()) return false
        val profile = if (loadedProfileId == profileId) state.value else readProfile(profileId)
        return persist(profile.copy(shows = profile.shows + (contentId to settings)), profileId).also { saved ->
            if (saved) ShuffleSurface.entries.forEach { shuffle.clearSelection(profileId, contentId, it) }
        }
    }

    private fun persist(profile: EpisodeShuffleProfile, profileId: Int): Boolean = runCatching {
        store(profileId, profile)
        if (profileId == activeProfile()) {
            loadedProfileId = profileId
            state.value = profile
        }
    }.isSuccess

    fun clearLocalState() {
        loadedProfileId = null
        state.value = EpisodeShuffleProfile()
        shuffle.clear()
    }
}

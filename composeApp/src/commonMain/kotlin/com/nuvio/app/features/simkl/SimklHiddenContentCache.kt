package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingSettingsRepository
import kotlinx.atomicfu.atomic

internal fun SimklSyncSnapshot.isHiddenFromContinueWatching(contentId: String): Boolean =
    hiddenContentIndex().contains(contentId)

internal fun SimklSyncSnapshot.hiddenFromContinueWatchingContentIds(): Set<String> =
    hiddenContentIndex().canonicalContentIds

private val hiddenContentIndexCache = atomic<SimklHiddenContentIndex?>(null)

private fun SimklSyncSnapshot.hiddenContentIndex(): SimklHiddenContentIndex {
    val animeIdPreference = TrackingSettingsRepository.uiState.value.simklAnimeIdPreference
    hiddenContentIndexCache.value?.let { cached ->
        if (cached.snapshot === this && cached.animeIdPreference == animeIdPreference) return cached
    }
    return hiddenContentIndex(animeIdPreference).also { hiddenContentIndexCache.value = it }
}

internal fun SimklSyncSnapshot.reconcileWatchedPlayback() =
    reconcileWatchedPlayback(TrackingSettingsRepository.uiState.value.simklAnimeIdPreference)

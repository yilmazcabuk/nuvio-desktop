package com.nuvio.app.features.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.ScreenActivityEffect
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.shuffle.EpisodeShuffle
import com.nuvio.app.features.shuffle.EpisodeShuffleProfile
import com.nuvio.app.features.shuffle.EpisodeShuffleRepository
import com.nuvio.app.features.shuffle.ShuffleSurface
import com.nuvio.app.features.shuffle.shuffleEpisodeProgress
import com.nuvio.app.features.shuffle.watchedShuffleEpisodes
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressClock
import com.nuvio.app.features.watchprogress.buildContinueWatchingEpisodeSubtitle
import com.nuvio.app.features.watchprogress.toUpNextContinueWatchingItem
import com.nuvio.app.features.watchprogress.toContinueWatchingItem
import kotlinx.coroutines.CancellationException

@Composable
internal fun rememberShuffleHomeItems(
    profileId: Int,
    items: List<ContinueWatchingItem>,
    candidates: List<CompletedSeriesCandidate>,
    progress: List<WatchProgressEntry>,
    watchedKeys: Set<String>,
    visibleProgress: List<WatchProgressEntry>,
): List<ContinueWatchingItem> {
    val profile by remember {
        EpisodeShuffleRepository.ensureLoaded()
        EpisodeShuffleRepository.uiState
    }.collectAsStateWithLifecycle()
    var visit by remember(profileId) { mutableStateOf(WatchProgressClock.nowEpochMs()) }
    var wasInactive by remember(profileId) { mutableStateOf(false) }
    ScreenActivityEffect(profileId) { active ->
        if (active && wasInactive) visit += 1
        wasInactive = !active
    }
    val content = remember(items, candidates, profile) {
        (items.map { it.parentMetaId to it.parentMetaType } + candidates.map { it.content.id to it.content.type })
            .distinctBy { it.first }.filter { (id, type) -> profile.settings(id, type).enabled }
    }
    var metadata by remember(profileId) { mutableStateOf<Map<String, MetaDetails>>(emptyMap()) }
    LaunchedEffect(profileId, content, visit) {
        for ((id, type) in content) {
            val meta = MetaDetailsRepository.peek(type, id) ?: try {
                MetaDetailsRepository.fetch(type, id)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }
            if (meta != null) metadata = metadata + (id to meta)
        }
    }
    return remember(profileId, profile, items, candidates, progress, watchedKeys, visit, metadata, visibleProgress) {
        val resumes = visibleProgress.filter {
            profile.settings(it.parentMetaId, it.parentMetaType).enabled &&
                !it.isEffectivelyCompleted && (it.lastPositionMs > 0 || it.progressFraction > 0)
        }.groupBy { it.parentMetaId }.mapValues { (_, entries) -> entries.maxBy { it.lastUpdatedEpochMs } }
        val withResumes = items.map { item ->
            val resume = resumes[item.parentMetaId]
            if (resume == null || (!item.isNextUp && item.videoId == resume.videoId)) item
            else resume.toContinueWatchingItem()
        }
        val seeds = candidates.filter { candidate ->
            items.none { it.parentMetaId == candidate.content.id } &&
                profile.settings(candidate.content.id, candidate.content.type).enabled
        }.mapNotNull { candidate ->
            val meta = metadata[candidate.content.id] ?: return@mapNotNull null
            val video = meta.videos.firstOrNull() ?: return@mapNotNull null
            candidate.toContinueWatchingSeed(meta).toUpNextContinueWatchingItem(video)
        }
        applyHomeShuffle(withResumes + seeds, profileId, profile, progress, watchedKeys,
            EpisodeShuffleRepository.shuffle, visit) { id -> metadata[id]?.videos }
    }
}

internal fun applyHomeShuffle(
    items: List<ContinueWatchingItem>,
    profileId: Int,
    profile: EpisodeShuffleProfile,
    progress: List<WatchProgressEntry>,
    watchedKeys: Set<String>,
    shuffle: EpisodeShuffle,
    visit: Long,
    videos: (String) -> List<MetaVideo>?,
): List<ContinueWatchingItem> = projectHomeShuffle(
    items, profileId, profile, progress, watchedKeys, shuffle, visit, videos,
    com.nuvio.app.features.watching.application.WatchingState,
) { season, episode, title -> buildContinueWatchingEpisodeSubtitle(season, episode, title) }

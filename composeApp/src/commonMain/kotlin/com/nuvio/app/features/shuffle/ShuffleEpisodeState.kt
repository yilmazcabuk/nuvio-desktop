package com.nuvio.app.features.shuffle

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.SeriesPrimaryAction
import com.nuvio.app.features.details.playLabel
import com.nuvio.app.features.details.resumeLabel
import com.nuvio.app.features.watching.application.WatchingState
import com.nuvio.app.features.watchprogress.WatchProgressEntry

internal fun watchedShuffleEpisodes(
    contentId: String,
    contentType: String,
    videos: List<MetaVideo>,
    watchedKeys: Set<String>,
): Set<Pair<Int, Int>> = watchedShuffleEpisodes(contentId, contentType, videos, watchedKeys, WatchingState)

internal fun MetaDetails.shufflePrimaryAction(
    profileId: Int,
    settings: EpisodeShuffleSettings,
    entries: List<WatchProgressEntry>,
    watchedKeys: Set<String>,
    visit: Long,
    shuffle: EpisodeShuffle = EpisodeShuffleRepository.shuffle,
    surface: ShuffleSurface = ShuffleSurface.DETAIL,
): SeriesPrimaryAction? {
    val resume = resumableShuffleEpisode(entries)
    if (resume != null) return SeriesPrimaryAction(
        label = resume.resumeLabel(), videoId = resume.videoId,
        seasonNumber = resume.seasonNumber, episodeNumber = resume.episodeNumber,
        episodeTitle = resume.episodeTitle, episodeThumbnail = resume.episodeThumbnail,
        resumePositionMs = resume.lastPositionMs,
    )
    val selected = shuffle.select(
        profileId, id, videos, settings.includeWatched,
        watchedShuffleEpisodes(id, type, videos, watchedKeys), shuffleEpisodeProgress(id, entries),
        surface, visit = visit,
    ) ?: return null
    return SeriesPrimaryAction(
        label = selected.playLabel(), videoId = selected.id,
        seasonNumber = selected.season, episodeNumber = selected.episode,
        episodeTitle = selected.title, episodeThumbnail = selected.thumbnail,
        resumePositionMs = null,
    )
}

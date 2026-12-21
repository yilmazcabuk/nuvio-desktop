package com.nuvio.app.features.watched

import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.normalizeSeasonNumber
import com.nuvio.app.features.details.sortedPlayableEpisodes
import com.nuvio.app.features.watching.adapters.toDomainReleasedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.buildPlaybackVideoId
import com.nuvio.app.features.watching.domain.hasWatchedAllMainSeasonEpisodes as domainHasWatchedAllMainSeasonEpisodes
import com.nuvio.app.features.watching.domain.releasedEpisodes
import com.nuvio.app.features.watching.domain.releasedMainSeasonEpisodes as domainReleasedMainSeasonEpisodes

fun MetaDetails.toSeriesWatchedItem(markedAtEpochMs: Long = 0L): WatchedItem =
    WatchedItem(
        id = id,
        type = type,
        name = name,
        poster = poster,
        releaseInfo = releaseInfo,
        markedAtEpochMs = markedAtEpochMs,
    )

fun MetaDetails.toEpisodeWatchedItem(
    video: MetaVideo,
    markedAtEpochMs: Long = 0L,
): WatchedItem =
    WatchedItem(
        id = id,
        type = type,
        name = video.title.ifBlank { name },
        poster = video.thumbnail ?: background ?: poster,
        releaseInfo = releaseInfo,
        season = video.season,
        episode = video.episode,
        videoId = video.id,
        markedAtEpochMs = markedAtEpochMs,
    )

fun MetaDetails.releasedPlayableEpisodes(release: EpisodeReleaseContext): List<MetaVideo> {
    val domainEpisodes = releasedEpisodes(
        episodes = sortedPlayableEpisodes().map(MetaVideo::toDomainReleasedEpisode),
        releaseContext = release,
    )
    val releasedIds = domainEpisodes.mapTo(linkedSetOf()) { episode -> episode.videoId }
    return sortedPlayableEpisodes().filter { episode -> episode.id in releasedIds }
}

fun MetaDetails.releasedMainSeasonEpisodes(release: EpisodeReleaseContext): List<MetaVideo> =
    run {
        val domainEpisodes = domainReleasedMainSeasonEpisodes(
            episodes = sortedPlayableEpisodes().map(MetaVideo::toDomainReleasedEpisode),
            releaseContext = release,
        )
        val releasedIds = domainEpisodes.mapTo(linkedSetOf()) { episode -> episode.videoId }
        sortedPlayableEpisodes().filter { episode -> episode.id in releasedIds }
    }

fun MetaDetails.previousReleasedEpisodesBefore(
    target: MetaVideo,
    release: EpisodeReleaseContext,
): List<MetaVideo> {
    val targetVideoId = episodePlaybackId(target)
    return releasedPlayableEpisodes(release)
        .takeWhile { episode -> episodePlaybackId(episode) != targetVideoId }
}

fun MetaDetails.releasedEpisodesForSeason(
    seasonNumber: Int?,
    release: EpisodeReleaseContext,
): List<MetaVideo> {
    val normalizedSeason = normalizeSeasonNumber(seasonNumber)
    return releasedPlayableEpisodes(release)
        .filter { episode -> normalizeSeasonNumber(episode.season) == normalizedSeason }
}

fun MetaDetails.hasWatchedAllMainSeasonEpisodes(
    release: EpisodeReleaseContext,
    isEpisodeWatched: (MetaVideo) -> Boolean,
): Boolean = domainHasWatchedAllMainSeasonEpisodes(
    episodes = sortedPlayableEpisodes().map(MetaVideo::toDomainReleasedEpisode),
    releaseContext = release,
    isEpisodeWatched = { domainEpisode ->
        sortedPlayableEpisodes().firstOrNull { episode -> episode.id == domainEpisode.videoId }?.let(isEpisodeWatched) == true
    },
)

fun MetaDetails.episodePlaybackId(video: MetaVideo): String =
    buildPlaybackVideoId(
        content = WatchingContentRef(type = type, id = id),
        seasonNumber = video.season,
        episodeNumber = video.episode,
        fallbackVideoId = video.id,
    )

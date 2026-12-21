package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.cloud.CloudLibraryContentType
import com.nuvio.app.features.details.MetaVideo

fun WatchProgressEntry.continueWatchingItem(
    providerPoster: (String?) -> String?,
    subtitle: (Int?, Int?, String?) -> String,
): ContinueWatchingItem {
    val normalizedEntry = normalizedCompletion()
    val cloudPosterUrl = normalizedEntry.cloudLibraryPosterFallbackUrl(providerPoster).nonBlankOrNull()
    val resolvedPoster = normalizedEntry.poster.nonBlankOrNull() ?: cloudPosterUrl
    val resolvedBackground = normalizedEntry.background.nonBlankOrNull()
    val resolvedEpisodeThumbnail = normalizedEntry.episodeThumbnail.nonBlankOrNull()
    val explicitResumeProgressFraction = normalizedEntry.normalizedProgressPercent
        ?.takeIf { durationMs <= 0L && it > 0f }
        ?.let { explicitPercent -> (explicitPercent / 100f).coerceIn(0f, 1f) }

    return ContinueWatchingItem(
        parentMetaId = normalizedEntry.parentMetaId,
        parentMetaType = normalizedEntry.parentMetaType,
        videoId = normalizedEntry.videoId,
        title = normalizedEntry.title,
        subtitle = subtitle(normalizedEntry.seasonNumber, normalizedEntry.episodeNumber, normalizedEntry.episodeTitle),
        imageUrl = resolvedEpisodeThumbnail ?: resolvedBackground ?: resolvedPoster,
        logo = normalizedEntry.logo.nonBlankOrNull(),
        poster = resolvedPoster,
        background = resolvedBackground,
        seasonNumber = normalizedEntry.seasonNumber,
        episodeNumber = normalizedEntry.episodeNumber,
        episodeTitle = normalizedEntry.episodeTitle.nonBlankOrNull(),
        episodeThumbnail = resolvedEpisodeThumbnail,
        pauseDescription = normalizedEntry.pauseDescription.nonBlankOrNull(),
        released = null,
        isNextUp = false,
        nextUpSeedSeasonNumber = null,
        nextUpSeedEpisodeNumber = null,
        resumePositionMs = if (explicitResumeProgressFraction != null) 0L else normalizedEntry.lastPositionMs,
        resumeProgressFraction = explicitResumeProgressFraction,
        durationMs = normalizedEntry.durationMs,
        progressFraction = normalizedEntry.progressFraction,
        isReleaseAlert = false,
        isNewSeasonRelease = false,
    )
}

private fun WatchProgressEntry.cloudLibraryPosterFallbackUrl(providerPoster: (String?) -> String?): String? {
    if (!contentType.equals(CloudLibraryContentType, ignoreCase = true) &&
        !parentMetaType.equals(CloudLibraryContentType, ignoreCase = true)
    ) {
        return null
    }
    return providerPoster(parentMetaId)
        ?: providerPoster(providerAddonId)
}

fun WatchProgressEntry.nextUpItem(
    nextEpisode: MetaVideo,
    releaseEpochMs: Long?,
    nowEpochMs: Long,
    subtitle: (Int?, Int?, String?) -> String,
): ContinueWatchingItem {
    val alertState = releaseAlertState(
        seedLastUpdatedEpochMs = lastUpdatedEpochMs,
        seedSeasonNumber = seasonNumber,
        nextSeasonNumber = nextEpisode.season,
        releaseEpochMs = releaseEpochMs,
        nowEpochMs = nowEpochMs,
    )
    val resolvedPoster = poster.nonBlankOrNull()
    val resolvedBackground = background.nonBlankOrNull()
    val resolvedCurrentEpisodeThumbnail = episodeThumbnail.nonBlankOrNull()
    val resolvedNextEpisodeThumbnail = nextEpisode.thumbnail.nonBlankOrNull()
    return ContinueWatchingItem(
        parentMetaId = parentMetaId,
        parentMetaType = parentMetaType,
        videoId = nextEpisode.id.takeIf { it.isNotBlank() } ?: buildPlaybackVideoId(
            parentMetaId = parentMetaId,
            seasonNumber = nextEpisode.season,
            episodeNumber = nextEpisode.episode,
            fallbackVideoId = nextEpisode.id,
        ),
        title = title,
        subtitle = subtitle(nextEpisode.season, nextEpisode.episode, nextEpisode.title),
        imageUrl = resolvedNextEpisodeThumbnail
            ?: resolvedCurrentEpisodeThumbnail
            ?: resolvedBackground
            ?: resolvedPoster,
        logo = logo.nonBlankOrNull(),
        poster = resolvedPoster,
        background = resolvedBackground,
        seasonNumber = nextEpisode.season,
        episodeNumber = nextEpisode.episode,
        episodeTitle = nextEpisode.title.nonBlankOrNull(),
        episodeThumbnail = resolvedNextEpisodeThumbnail,
        pauseDescription = nextEpisode.overview.nonBlankOrNull(),
        released = nextEpisode.released.nonBlankOrNull(),
        isNextUp = true,
        nextUpSeedSeasonNumber = seasonNumber,
        nextUpSeedEpisodeNumber = episodeNumber,
        resumePositionMs = 0L,
        resumeProgressFraction = null,
        durationMs = 0L,
        progressFraction = 0f,
        isReleaseAlert = alertState.isReleaseAlert,
        isNewSeasonRelease = alertState.isNewSeasonRelease,
    )
}

private fun String?.nonBlankOrNull(): String? = this?.takeIf { it.isNotBlank() }

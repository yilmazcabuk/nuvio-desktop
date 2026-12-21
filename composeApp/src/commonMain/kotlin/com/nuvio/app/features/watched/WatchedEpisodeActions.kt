package com.nuvio.app.features.watched

import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo

fun MetaDetails.releasedPlayableEpisodes(todayIsoDate: String) =
    releasedPlayableEpisodes(episodeReleaseContext(todayIsoDate))

fun MetaDetails.releasedMainSeasonEpisodes(todayIsoDate: String) =
    releasedMainSeasonEpisodes(episodeReleaseContext(todayIsoDate))

fun MetaDetails.previousReleasedEpisodesBefore(target: MetaVideo, todayIsoDate: String) =
    previousReleasedEpisodesBefore(target, episodeReleaseContext(todayIsoDate))

fun MetaDetails.releasedEpisodesForSeason(seasonNumber: Int?, todayIsoDate: String) =
    releasedEpisodesForSeason(seasonNumber, episodeReleaseContext(todayIsoDate))

fun MetaDetails.hasWatchedAllMainSeasonEpisodes(
    todayIsoDate: String,
    isEpisodeWatched: (MetaVideo) -> Boolean,
): Boolean = hasWatchedAllMainSeasonEpisodes(episodeReleaseContext(todayIsoDate), isEpisodeWatched)

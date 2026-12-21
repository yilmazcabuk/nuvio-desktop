package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.i18n.localizedSeasonEpisodeCode
import com.nuvio.app.core.i18n.localizedEpisodeTitle
import com.nuvio.app.features.cloud.cloudLibraryProviderPosterUrl
import com.nuvio.app.features.details.MetaVideo
import kotlinx.serialization.Serializable

@Serializable
enum class ContinueWatchingSectionStyle {
    Card,
    Wide,
    Poster,
}

data class ContinueWatchingPreferencesUiState(
    val isVisible: Boolean = true,
    val style: ContinueWatchingSectionStyle = ContinueWatchingSectionStyle.Card,
    val upNextFromFurthestEpisode: Boolean = true,
    val useEpisodeThumbnails: Boolean = true,
    val showUnairedNextUp: Boolean = true,
    val showPremieresInCw: Boolean = true,
    val blurNextUp: Boolean = false,
    val dismissedNextUpKeys: Set<String> = emptySet(),
    val showResumePromptOnLaunch: Boolean = true,
    val sortMode: ContinueWatchingSortMode = ContinueWatchingSortMode.DEFAULT,
    val clickAction: ContinueWatchingClickAction = ContinueWatchingClickAction.STREAM,
)

internal fun WatchProgressEntry.toContinueWatchingItem(): ContinueWatchingItem =
    continueWatchingItem({ id -> id?.let { cloudLibraryProviderPosterUrl(it) } }, ::buildContinueWatchingEpisodeSubtitle)

internal fun WatchProgressEntry.toUpNextContinueWatchingItem(nextEpisode: MetaVideo): ContinueWatchingItem =
    nextUpItem(
        nextEpisode, parseReleaseDateToEpochMs(nextEpisode.released), WatchProgressClock.nowEpochMs(),
        ::buildContinueWatchingEpisodeSubtitle,
    )

internal fun buildContinueWatchingEpisodeSubtitle(
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeTitle: String?,
): String {
    val episodeCode = localizedSeasonEpisodeCode(seasonNumber, episodeNumber)
    val title = localizedEpisodeTitle(episodeTitle, episodeNumber)
    return listOfNotNull(episodeCode, title).joinToString(" • ")
}

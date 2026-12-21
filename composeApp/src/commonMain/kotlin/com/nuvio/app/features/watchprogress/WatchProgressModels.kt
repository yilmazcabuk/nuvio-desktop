package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.i18n.localizedSeasonEpisodeCode
import com.nuvio.app.core.i18n.localizedEpisodeTitle
import com.nuvio.app.features.cloud.CloudLibraryContentType
import com.nuvio.app.features.cloud.cloudLibraryProviderPosterUrl
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.tracking.WatchProgressSource
import kotlinx.serialization.Serializable

@Serializable
enum class ContinueWatchingSectionStyle {
    Card,
    Wide,
    Poster,
}

data class WatchProgressUiState(
    val source: WatchProgressSource = WatchProgressSource.NUVIO_SYNC,
    val entries: List<WatchProgressEntry> = emptyList(),
    val hiddenContentIds: Set<String> = emptySet(),
    val hasLoadedRemoteProgress: Boolean = false,
) {
    val byProgressKey: Map<String, WatchProgressEntry>
        get() = entries.newestByProgressKey()

    /** Secondary compatibility lookup; multiple server rows may share a video id. */
    val byVideoId: Map<String, WatchProgressEntry>
        get() = entries
            .groupBy(WatchProgressEntry::videoId)
            .mapNotNull { (videoId, candidates) ->
                candidates.resolveProgressForVideo(videoId)?.let { entry -> videoId to entry }
            }
            .toMap()

    fun byVideoIdForContent(parentMetaId: String): Map<String, WatchProgressEntry> =
        entries
            .filter { entry -> entry.parentMetaId == parentMetaId }
            .groupBy(WatchProgressEntry::videoId)
            .mapValues { (_, candidates) -> candidates.maxWith(watchProgressEntryFreshnessComparator) }

    fun progressForVideo(
        videoId: String,
        parentMetaId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): WatchProgressEntry? = entries.resolveProgressForVideo(
        videoId = videoId,
        parentMetaId = parentMetaId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    val continueWatchingEntries: List<WatchProgressEntry>
        get() = entries.continueWatchingEntries(limit = ContinueWatchingLimit)
}

@Serializable
data class WatchProgressPlaybackSession(
    val profileId: Int,
    val contentType: String,
    val parentMetaId: String,
    val parentMetaType: String,
    val videoId: String,
    val title: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val providerName: String? = null,
    val providerAddonId: String? = null,
    val lastStreamTitle: String? = null,
    val lastStreamSubtitle: String? = null,
    val pauseDescription: String? = null,
    val lastSourceUrl: String? = null,
)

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

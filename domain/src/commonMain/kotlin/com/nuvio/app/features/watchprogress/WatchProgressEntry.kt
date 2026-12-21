package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.tracking.TrackingAttributedItem
import com.nuvio.app.features.watching.domain.WatchingContentRef

const val WatchProgressSourceLocal = "local"
const val WatchProgressSourceTraktPlayback = "trakt_playback"
const val WatchProgressSourceTraktHistory = "trakt_history"
const val WatchProgressSourceTraktShowProgress = "trakt_show_progress"
const val WatchProgressSourceSimklPlayback = "simkl_playback"

data class WatchProgressEntry(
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
    val lastPositionMs: Long,
    val durationMs: Long,
    val lastUpdatedEpochMs: Long,
    val providerName: String? = null,
    val providerAddonId: String? = null,
    val lastStreamTitle: String? = null,
    val lastStreamSubtitle: String? = null,
    val pauseDescription: String? = null,
    val lastSourceUrl: String? = null,
    val isCompleted: Boolean = false,
    val progressPercent: Float? = null,
    val source: String = WatchProgressSourceLocal,
    override val trackingProviderId: String? = null,
    override val trackingProviderItemId: String? = null,
    override val trackingSourceUrl: String? = null,
    /** Stable server/storage identity. [videoId] remains the playback identity. */
    val progressKey: String? = null,
    val excludedNextUpSeasons: Set<Int> = emptySet(),
) : TrackingAttributedItem {
    override val trackingContentId: String
        get() = parentMetaId

    private fun progress() = PlaybackProgress(lastPositionMs, durationMs, progressPercent, isCompleted)

    val normalizedProgressPercent: Float?
        get() = progress().normalizedProgressPercent

    val isEffectivelyCompleted: Boolean
        get() = progress().isEffectivelyCompleted

    val progressFraction: Float
        get() = progress().progressFraction

    val isEpisode: Boolean
        get() = seasonNumber != null && episodeNumber != null

    val isResumable: Boolean
        get() = !isEffectivelyCompleted

    fun normalizedCompletion(): WatchProgressEntry {
        val current = progress()
        val normalized = current.normalizedCompletion()
        if (current === normalized) return this
        return copy(
            lastPositionMs = normalized.lastPositionMs,
            isCompleted = normalized.isCompleted,
            progressPercent = normalized.progressPercent,
        )
    }

    fun resolveResumePosition(actualDurationMs: Long): Long = progress().resolveResumePosition(actualDurationMs)

    fun isInProgress(historyOnly: Boolean): Boolean = progress().isInProgress(historyOnly)
}

fun buildPlaybackVideoId(
    parentMetaId: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
    fallbackVideoId: String? = null,
): String = com.nuvio.app.features.watching.domain.buildPlaybackVideoId(
    content = WatchingContentRef(type = "", id = parentMetaId),
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    fallbackVideoId = fallbackVideoId,
)

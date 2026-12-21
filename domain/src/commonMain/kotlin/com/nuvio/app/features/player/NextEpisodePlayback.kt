package com.nuvio.app.features.player

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.player.skip.NextEpisodeInfo
import com.nuvio.app.features.player.skip.NextEpisodeThresholdMode
import com.nuvio.app.features.player.skip.PlayerNextEpisodeRules
import com.nuvio.app.features.player.skip.SkipInterval
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamAutoPlayRules
import com.nuvio.app.features.streams.StreamAutoPlaySource
import com.nuvio.app.features.streams.StreamItem

fun nextAiredVideo(next: NextEpisodeInfo?, videos: List<MetaVideo>): MetaVideo? {
    if (next == null || !next.hasAired) return null
    return videos.firstOrNull { it.id == next.videoId }
}

fun shouldPreloadNextEpisode(
    positionMs: Long,
    durationMs: Long,
    timeoutSeconds: Int,
    skipIntervals: List<SkipInterval>,
    thresholdMode: NextEpisodeThresholdMode,
    thresholdPercent: Float,
    thresholdMinutesBeforeEnd: Float,
): Boolean {
    val leadMs = (timeoutSeconds * 1_000L).coerceIn(10_000L, 30_000L)
    if (durationMs > 0 && durationMs - positionMs <= leadMs) return true
    if (PlayerNextEpisodeRules.shouldShowNextEpisodeCard(
            positionMs + leadMs, durationMs, skipIntervals, thresholdMode, thresholdPercent, thresholdMinutesBeforeEnd,
        )
    ) return true
    val postCredits = PlayerNextEpisodeRules.postCreditsSkipStartMs(skipIntervals, durationMs)
    return postCredits != null && positionMs + leadMs >= postCredits
}

class NextEpisodePlayback(
    mode: StreamAutoPlayMode,
    source: StreamAutoPlaySource,
    selectedAddons: Set<String>,
    selectedPlugins: Set<String>,
    regex: String,
    autoPlayNext: Boolean,
    allowNextFallback: Boolean,
    private val preferBingeGroup: Boolean,
    bingeGroup: String?,
) {
    private val overrideManual = mode == StreamAutoPlayMode.MANUAL && (autoPlayNext || preferBingeGroup)
    val bingeGroupOnly = overrideManual && (!autoPlayNext || !allowNextFallback) && preferBingeGroup
    val mode = if (overrideManual) StreamAutoPlayMode.FIRST_STREAM else mode
    val source = if (overrideManual) StreamAutoPlaySource.ALL_SOURCES else source
    val selectedAddons = if (overrideManual) emptySet() else selectedAddons
    val selectedPlugins = if (overrideManual) emptySet() else selectedPlugins
    val regex = if (overrideManual) "" else regex
    private val preferredGroup = bingeGroup.takeIf { preferBingeGroup }

    fun coordinator(
        rules: StreamAutoPlayRules<StreamItem>,
        installedAddonNames: Set<String>,
        debridEnabled: Boolean,
        resolverProviderId: String?,
    ): NextEpisodeStreamSelectionCoordinator {
        fun select(streams: List<StreamItem>, groupOnly: Boolean) = rules.selectAutoPlayStream(
            streams = streams,
            mode = mode,
            regexPattern = regex,
            source = source,
            installedAddonNames = installedAddonNames,
            selectedAddons = selectedAddons,
            selectedPlugins = selectedPlugins,
            preferredBingeGroup = preferredGroup,
            preferBingeGroupInSelection = preferBingeGroup,
            bingeGroupOnly = groupOnly,
            debridEnabled = debridEnabled,
            activeResolverProviderId = resolverProviderId,
        )

        return NextEpisodeStreamSelectionCoordinator(
            selectAfterDelay = { select(it, bingeGroupOnly) },
            selectPreferred = { if (preferredGroup != null) select(it, true) else null },
        )
    }
}

package com.nuvio.app.features.player

import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.displayTitle
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.debrid.DebridSettingsRepository
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.debrid.toastMessage
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.downloads.DownloadItem
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.player.skip.NextEpisodeInfo
import com.nuvio.app.features.player.skip.PlayerNextEpisodeRules
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamAutoPlaySelector
import com.nuvio.app.features.streams.StreamsUiState
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.usenet.UsenetPlayback
import com.nuvio.app.features.watching.domain.isShortPlaceholderDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun PlayerScreenRuntime.isAtNextEpisodeThreshold(): Boolean {
    if (playbackSnapshotKey != activePlaybackKey || playbackSnapshot.isLoading ||
        !initialSeekApplied || isScrubbingTimeline || errorMessage != null ||
        isShortPlaceholderDuration(playbackSnapshot.durationMs)
    ) return false
    // Preload: trigger source fetch before the button appears
    if (playerSettingsUiState.preloadNextEpisodeSources && !nextEpisodePreloadTriggered && nextEpisodeInfo != null && !isNetworkOffline()) {
        if (shouldPreloadNextEpisode(
                positionMs = playbackSnapshot.positionMs,
                durationMs = playbackSnapshot.durationMs,
                timeoutSeconds = playerSettingsUiState.streamAutoPlayTimeoutSeconds,
                skipIntervals = skipIntervals,
                thresholdMode = playerSettingsUiState.nextEpisodeThresholdMode,
                thresholdPercent = playerSettingsUiState.nextEpisodeThresholdPercent,
                thresholdMinutesBeforeEnd = playerSettingsUiState.nextEpisodeThresholdMinutesBeforeEnd,
            )
        ) preloadNextEpisodeSources()
    }
    return playbackSnapshot.isEnded || PlayerNextEpisodeRules.shouldShowNextEpisodeCard(
        positionMs = playbackSnapshot.positionMs,
        durationMs = playbackSnapshot.durationMs,
        skipIntervals = skipIntervals,
        thresholdMode = playerSettingsUiState.nextEpisodeThresholdMode,
        thresholdPercent = playerSettingsUiState.nextEpisodeThresholdPercent,
        thresholdMinutesBeforeEnd = playerSettingsUiState.nextEpisodeThresholdMinutesBeforeEnd,
    )
}

internal fun PlayerScreenRuntime.cancelNextEpisodeAutoPlay() {
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    nextEpisodeAutoPlayAutomatic = false
    nextEpisodeAutoPlaySearching = false
    nextEpisodeAutoPlaySourceName = null
    nextEpisodeAutoPlayCountdown = null
}

internal fun CoroutineScope.launchPlayerNextEpisodeAutoPlay(
    previousJob: Job?,
    nextEpisodeInfo: NextEpisodeInfo?,
    allEpisodes: List<MetaVideo>,
    parentMetaId: String,
    parentMetaType: String,
    contentType: String?,
    settings: PlayerSettingsUiState,
    currentStreamBingeGroup: String?,
    onDownloadedEpisodeSelected: (DownloadItem, MetaVideo) -> Unit,
    /** The source auto-play picked, the episode, and the sources tried before the source. */
    onEpisodeStreamSelected: (StreamItem, MetaVideo, PlayerSourceFallbackTried) -> Unit,
    onManualSelectionRequired: (MetaVideo) -> Unit,
    onSearchingChanged: (Boolean) -> Unit,
    onSourceNameChanged: (String?) -> Unit,
    onCountdownChanged: (Int?) -> Unit,
    onNextEpisodeCardVisibleChanged: (Boolean) -> Unit,
): Job? {
    val nextVideo = nextAiredVideo(nextEpisodeInfo, allEpisodes) ?: return null

    val downloadedNextEpisode = DownloadsRepository.findPlayableDownload(
        parentMetaId = parentMetaId,
        seasonNumber = nextVideo.season,
        episodeNumber = nextVideo.episode,
        videoId = nextVideo.id,
    )
    if (downloadedNextEpisode != null) {
        onDownloadedEpisodeSelected(downloadedNextEpisode, nextVideo)
        return null
    }

    // Offline: the auto-play fan-out is a network search, so skip it entirely.
    if (isNetworkOffline()) return null

    previousJob?.cancel()
    onSearchingChanged(true)
    onSourceNameChanged(null)
    onCountdownChanged(null)

    val type = contentType ?: parentMetaType
    val playback = NextEpisodePlayback(
        mode = settings.streamAutoPlayMode,
        source = settings.streamAutoPlaySource,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins,
        regex = settings.streamAutoPlayRegex,
        autoPlayNext = settings.streamAutoPlayNextEpisodeEnabled,
        allowNextFallback = settings.streamAutoPlayNextEpisodeFallbackEnabled,
        preferBingeGroup = settings.streamAutoPlayPreferBingeGroup,
        bingeGroup = currentStreamBingeGroup,
    )
    val sources = PlayerEpisodeSources(type, parentMetaId, nextVideo, settings)
    return launch {
        if (isNetworkOffline()) {
            onSearchingChanged(false)
            return@launch
        }
        val selected = prepareNextEpisode(
            sources = sources,
            playback = playback,
            timeoutSeconds = settings.streamAutoPlayTimeoutSeconds,
            maxFallbackSources = if (settings.streamAutoPlayFallbackActive) settings.streamAutoPlayFallbackMaxSources else 0,
            onFailure = { result -> result.toastMessage()?.let { NuvioToastController.show(it) } },
        )
        onSearchingChanged(false)
        if (selected == null) {
            if (playback.mode == StreamAutoPlayMode.MANUAL) onNextEpisodeCardVisibleChanged(false)
            onManualSelectionRequired(nextVideo)
            if (playback.mode != StreamAutoPlayMode.MANUAL) onNextEpisodeCardVisibleChanged(false)
            return@launch
        }
        val stream = selected.stream
        onSourceNameChanged((stream.name?.takeIf { it.isNotBlank() } ?: stream.addonName).trim())
        countDownNextEpisode(onCountdownChanged)
        onEpisodeStreamSelected(stream, nextVideo, selected.tried)
        onNextEpisodeCardVisibleChanged(false)
        onCountdownChanged(null)
        onSourceNameChanged(null)
    }
}

private fun StreamsUiState.nextEpisodeStreams() = NextEpisodeStreams(groups, isAnyLoading)

private class PlayerEpisodeSources(
    private val type: String,
    private val parentMetaId: String,
    private val video: MetaVideo,
    private val settings: PlayerSettingsUiState,
) : NextEpisodeSources<DirectDebridPlayableResult> {
    override val updates = PlayerStreamsRepository.episodeStreamsState.map { it.nextEpisodeStreams() }
    override fun current() = PlayerStreamsRepository.episodeStreamsState.value.nextEpisodeStreams()

    override fun load(forceRefresh: Boolean) {
        PlayerStreamsRepository.loadEpisodeStreams(
            type = type,
            parentMetaId = parentMetaId,
            videoId = video.id,
            season = video.season,
            episode = video.episode,
            forceRefresh = forceRefresh,
        )
    }

    override fun coordinator(playback: NextEpisodePlayback): NextEpisodeStreamSelectionCoordinator {
        val addons = AddonRepository.uiState.value.addons.enabledAddons().map { it.displayTitle }.toSet()
        val debrid = DebridSettingsRepository.snapshot()
        return playback.coordinator(
            rules = StreamAutoPlaySelector,
            installedAddonNames = addons + UsenetPlayback.autoPlayAddonNames(),
            debridEnabled = debrid.canResolvePlayableLinks,
            resolverProviderId = debrid.activeResolverProviderId,
        )
    }

    override suspend fun resolve(stream: StreamItem): PlayerSourceResolveAttempt<StreamItem, DirectDebridPlayableResult> =
        when (val result = DirectDebridPlaybackResolver.resolveToPlayableStream(stream, video.season, video.episode)) {
            is DirectDebridPlayableResult.Success -> PlayerSourceResolveAttempt.Resolved(result.stream)
            else -> PlayerSourceResolveAttempt.Failed(result)
        }

    override fun nextCandidate(failed: StreamItem, triedKeys: Set<String>) = nextSourceFallbackCandidate(
        streams = current().streams,
        settings = settings,
        triedKeys = triedKeys,
        failedAddonId = failed.addonId,
        failedInfoHash = failed.p2pInfoHash,
    )
}

internal fun PlayerScreenRuntime.preloadNextEpisodeSources() {
    if (nextEpisodePreloadTriggered) return
    val nextEp = nextEpisodeInfo ?: return
    if (nextEp.hasAired != true) return
    val type = contentType ?: return
    // Offline: preloading streams is a network search; retry once connectivity returns.
    if (isNetworkOffline()) return

    nextEpisodePreloadTriggered = true
    nextEpisodePreloadJob?.cancel()
    nextEpisodePreloadJob = scope.launch {
        PlayerStreamsRepository.loadEpisodeStreams(
            type = type,
            parentMetaId = parentMetaId,
            videoId = nextEp.videoId,
            season = nextEp.season,
            episode = nextEp.episode
        )
    }
}

internal fun PlayerScreenRuntime.cancelNextEpisodePreload() {
    nextEpisodePreloadJob?.cancel()
    nextEpisodePreloadJob = null
    nextEpisodePreloadTriggered = false
}

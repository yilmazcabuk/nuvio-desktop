package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.usenet_indexer_search_failed
import nuvio.composeapp.generated.resources.usenet_indexer_search_paused
import nuvio.composeapp.generated.resources.usenet_size_pack
import nuvio.composeapp.generated.resources.usenet_size_pack_share
import nuvio.composeapp.generated.resources.usenet_size_season
import nuvio.composeapp.generated.resources.usenet_size_season_share
import org.jetbrains.compose.resources.getString

/** Shared wiring for builds that can load the engine. All storage and native resources are lazy. */
internal abstract class EngineUsenetPlatform : UsenetOperations {
    protected abstract val ready: Boolean
    protected abstract val unavailableReason: String
    protected abstract val indexerStateStorage: NewznabStateStorage
    protected abstract val unplayableStorage: UnplayableReleaseStorage
    protected abstract val statsStorage: UsenetStatsStorage
    protected abstract fun createHost(): UsenetEngineHost

    // Exists from the start, so screens can watch it before the stored list is first read.
    private val outcomeRevision = MutableStateFlow(0)
    private val unplayable by lazy { UnplayableReleases(unplayableStorage, outcomeRevision) }
    protected val sourceStats by lazy { UsenetSourceStats(statsStorage) }
    private val noStats = MutableStateFlow(0)
    private val client by lazy { NewznabClient(indexerStateStorage, sourceStats) { UsenetRepository.engineSettings().searchAgent } }
    private val service by lazy {
        BuiltInUsenetService(client, unplayable = unplayable, labels = ::localizedLabels, stats = sourceStats,
            catalog = AppUsenetCatalogSource,
            sizeBadges = { withContext(Dispatchers.Main) { StreamBadgeSettingsRepository.showFileSizeBadgesSnapshot() } })
    }
    protected val sidecar by lazy {
        UsenetSidecar(createHost(), { UsenetRepository.engineSettings() }, unplayable, sourceStats)
    }

    override suspend fun testIndexer(indexer: UsenetIndexer): Boolean = withContext(Dispatchers.IO) {
        try {
            indexer.validate()
            client.verify(indexer)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override val indexerStatusChanges: StateFlow<Int> get() = client.statusChanges

    override fun indexerStatus(indexer: UsenetIndexer): UsenetIndexerStatus = client.status(indexer)

    override fun search(
        config: UsenetSourceConfiguration,
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        groupName: String,
        contentId: String?,
    ): Flow<UsenetSearchUpdate> {
        if (!ready || !config.ready) return emptyFlow()
        // The engine is likely needed soon: start Go and its trust roots while the indexers answer.
        sidecar.prewarmForSources()
        return service.search(config, type, videoId, season, episode, groupName, BUILT_IN_USENET_GROUP_ID, contentId)
            .flowOn(Dispatchers.IO)
    }

    override val outcomeChanges: StateFlow<Int> = outcomeRevision.asStateFlow()

    override fun arrangeOutcomes(groups: List<AddonStreamGroup>, availableFirst: Boolean): List<AddonStreamGroup> {
        if (!ready || groups.none { it.addonId == BUILT_IN_USENET_GROUP_ID }) return groups
        return BuiltInUsenetService.arrangeOutcomes(groups, BUILT_IN_USENET_GROUP_ID, unplayable::contains,
            unplayable::played, availableFirst, unplayable::sibling)
    }

    override suspend fun prepare(stream: StreamItem, season: Int?, episode: Int?, profileId: Int): StreamItem {
        check(ready) { unavailableReason }
        return prepareUsenetPlayback { sidecar.resolve(stream, season, episode, profileId) }
    }

    override fun release(url: String?) {
        if (ready) sidecar.release(url)
    }

    override fun restoredStream(nzbUrl: String, name: String, title: String?, size: Long?, publishedAt: Long?, series: Boolean): StreamItem? {
        if (!ready) return null
        val config = UsenetRepository.sources()
        val restored = BuiltInUsenetService.restoredStream(nzbUrl, name, title, size, publishedAt, config, series)
            ?.takeUnless(unplayable::contains) ?: return null
        // No search lists it: its download and playback count for the indexer its link names.
        UsenetKeptLinks.indexerOf(nzbUrl, config)?.let { indexer ->
            sourceStats.remember(listOfNotNull(restored.nzbUrl), indexer.id, if (series) ContentKind.SHOW else ContentKind.MOVIE)
        }
        return restored
    }

    override fun prefetch(owner: Any, stream: StreamItem, season: Int?, episode: Int?, profileId: Int) {
        if (ready) sidecar.prefetch(owner, stream, season, episode, profileId)
    }

    override fun cancelPrefetch(owner: Any) {
        if (ready) sidecar.cancelPrefetch(owner)
    }

    override fun isEngineUrl(url: String?): Boolean = url != null && UsenetEngineUrls.isSession(url)

    override fun onFirstFrame(url: String?) {
        if (ready && url != null && UsenetEngineUrls.isSession(url)) sidecar.firstFrame(url)
    }

    override fun markStartup(url: String, name: String) {
        if (ready && UsenetEngineUrls.isSession(url)) sidecar.markStartup(url, name)
    }

    override fun markStartupValue(url: String, name: String, value: Long) {
        if (ready && UsenetEngineUrls.isSession(url)) sidecar.markStartupValue(url, name, value)
    }

    override val lastStartupReport: StateFlow<String> get() = UsenetStartupReports.latest

    override fun onPlaybackFailure(url: String?, failure: String?) {
        if (ready && url != null && UsenetEngineUrls.isSession(url)) sidecar.playbackFailed(url, failure)
    }

    protected open val prewarmOnLaunch: Boolean
        get() = UsenetRepository.isSupported && UsenetRepository.engineSettings().prewarmOnLaunch

    override fun onAppForegrounded() {
        UsenetSidecar.appForeground = true
        if (ready && prewarmOnLaunch) sidecar.prewarm()
    }

    override fun onAppBackgrounded() {
        UsenetSidecar.appForeground = false
        if (ready) {
            sidecar.onAppBackgrounded()
            // Counts held back from frequent saves are written before the app may be stopped.
            sourceStats.flush()
        }
    }

    override val statsRevision: StateFlow<Int> get() = if (ready) sourceStats.revision else noStats.asStateFlow()

    override fun stats(indexers: List<UsenetIndexer>, providers: List<UsenetProvider>): UsenetStatsSnapshot {
        if (!ready) return UsenetStatsSnapshot()
        sourceStats.load()
        sourceStats.flush()
        val period = sourceStats.period.value
        val content = sourceStats.content.value
        return UsenetStatsSnapshot(
            period = period,
            content = content,
            indexers = indexers.associate { indexer ->
                indexer.id to IndexerStatsUi(
                    sourceStats.indexer(indexer.id, period, content),
                    sourceStats.indexerToday(indexer.id, content),
                    sourceStats.indexerSince(indexer.id),
                )
            },
            providers = providers.associate { provider ->
                provider.id to ProviderStatsUi(sourceStats.provider(provider.id, period, content), sourceStats.providerSince(provider.id))
            },
        )
    }

    override fun setStatsPeriod(period: StatsPeriod) {
        if (ready) sourceStats.setPeriod(period)
    }

    override fun setStatsContent(content: StatsContent) {
        if (ready) sourceStats.setContent(content)
    }

    override fun resetStats() {
        if (ready) sourceStats.reset()
    }

    override fun previewRanking(profile: StreamRankingProfile, samples: List<RankingSample>, mediaType: String): RankingPreview? {
        // Indexer names sort by their priority, as the indexers of real results do; equal priorities tie.
        val indexerOrder = UsenetRepository.sources().indexers.groupBy { it.name.lowercase() }
            .mapValues { (_, entries) -> entries.minOf { it.priority } }
        return RankingPreviewer.preview(profile, samples, mediaType, indexerOrder)
    }

    private suspend fun localizedLabels(): UsenetLabels = runCatching {
        UsenetLabels(
            indexerPaused = getString(Res.string.usenet_indexer_search_paused),
            indexerFailed = getString(Res.string.usenet_indexer_search_failed),
            sizeSeasonShare = getString(Res.string.usenet_size_season_share),
            sizePackShare = getString(Res.string.usenet_size_pack_share),
            sizeSeason = getString(Res.string.usenet_size_season),
            sizePack = getString(Res.string.usenet_size_pack),
        )
    }.getOrDefault(UsenetLabels())
}

internal suspend fun <T> prepareUsenetPlayback(resolve: suspend () -> T): T =
    try {
        resolve()
    } catch (e: CancellationException) {
        throw e
    } catch (e: UsenetPreparationException) {
        val scope = when (e.scope) {
            UsenetPreparationException.Scope.SOURCE -> UsenetFailureScope.SOURCE
            UsenetPreparationException.Scope.PROVIDER -> UsenetFailureScope.PROVIDER
            UsenetPreparationException.Scope.ENGINE -> UsenetFailureScope.ENGINE
        }
        throw UsenetPlaybackException(e.message.orEmpty(), e.failure, scope)
    } catch (e: Exception) {
        throw UsenetPlaybackException(e.message ?: e::class.simpleName.orEmpty())
    }

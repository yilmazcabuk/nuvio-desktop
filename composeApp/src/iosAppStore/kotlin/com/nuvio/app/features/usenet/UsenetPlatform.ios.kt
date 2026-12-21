package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** The App Store build links no Usenet engine: the feature stays hidden. */
internal actual val platformUsenetOperations: UsenetOperations = object : UsenetOperations {
    private val unchanged = MutableStateFlow(0).asStateFlow()

    override val isSupported: Boolean = false

    override val providerToolsSupported: Boolean = false

    override fun loadSources(profileId: Int): UsenetSourceConfiguration = UsenetSourceConfiguration()

    override fun saveSources(profileId: Int, value: UsenetSourceConfiguration) {
        throw UnsupportedOperationException("Usenet is not available on this device")
    }

    override fun removeProfile(profileId: Int) = Unit

    override fun clearAll() = Unit

    override fun loadEngineSettings(): UsenetConfiguration = UsenetConfiguration()

    override fun saveEngineSettings(value: UsenetConfiguration) = Unit

    override suspend fun testProvider(provider: UsenetProvider, allowPrivateNetwork: Boolean): UsenetProviderTestResult =
        UsenetProviderTestResult.UNREACHABLE

    override suspend fun testIndexer(indexer: UsenetIndexer): Boolean = false

    override suspend fun tuneProvider(
        provider: UsenetProvider,
        allowPrivateNetwork: Boolean,
        pipeline: Int,
        onProgress: (TuneProgress) -> Unit,
    ): TuneOutcome = TuneOutcome.Failed(TuneFailure.CONNECT, UsenetProviderTestResult.UNREACHABLE)

    override val indexerStatusChanges: StateFlow<Int> = unchanged

    override fun indexerStatus(indexer: UsenetIndexer): UsenetIndexerStatus = UsenetIndexerStatus()

    override fun search(
        config: UsenetSourceConfiguration,
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        groupName: String,
        contentId: String?,
    ): Flow<UsenetSearchUpdate> = emptyFlow()

    override val outcomeChanges: StateFlow<Int> = unchanged

    override fun arrangeOutcomes(groups: List<AddonStreamGroup>, availableFirst: Boolean): List<AddonStreamGroup> = groups

    override suspend fun prepare(stream: StreamItem, season: Int?, episode: Int?, profileId: Int): StreamItem =
        throw UsenetPlaybackException("Usenet is not available on this device")

    override fun release(url: String?) = Unit

    override fun markStartup(url: String, name: String) = Unit

    override fun markStartupValue(url: String, name: String, value: Long) = Unit

    override val lastStartupReport: StateFlow<String> = MutableStateFlow("").asStateFlow()

    override val statsRevision: StateFlow<Int> = MutableStateFlow(0).asStateFlow()

    override fun stats(indexers: List<UsenetIndexer>, providers: List<UsenetProvider>): UsenetStatsSnapshot = UsenetStatsSnapshot()

    override fun setStatsPeriod(period: StatsPeriod) = Unit

    override fun setStatsContent(content: StatsContent) = Unit

    override fun resetStats() = Unit

    override fun restoredStream(nzbUrl: String, name: String, title: String?, size: Long?, publishedAt: Long?, series: Boolean): StreamItem? = null

    override fun prefetch(owner: Any, stream: StreamItem, season: Int?, episode: Int?, profileId: Int) = Unit

    override fun cancelPrefetch(owner: Any) = Unit

    override fun previewRanking(profile: StreamRankingProfile, samples: List<RankingSample>, mediaType: String): RankingPreview? = null

    override fun isEngineUrl(url: String?): Boolean = false

    override fun onFirstFrame(url: String?) = Unit

    override fun onPlaybackFailure(url: String?, failure: String?) = Unit

    override fun onAppForegrounded() = Unit

    override fun onAppBackgrounded() = Unit

    override fun dateTime(epochMs: Long): String = clockTime(epochMs)

    override fun clockTime(epochMs: Long): String = ""
}

package com.nuvio.app.features.usenet

/** An indexer's counts in the chosen period, today's, and since when it is counted. */
data class IndexerStatsUi(val counts: IndexerCounts? = null, val today: IndexerCounts? = null, val since: Long? = null)

data class ProviderStatsUi(val counts: ProviderCounts? = null, val since: Long? = null)

/** What the statistics page shows, by source id, for the chosen filters. */
data class UsenetStatsSnapshot(
    val period: StatsPeriod = StatsPeriod.LAST_30_DAYS,
    val content: StatsContent = StatsContent.ALL,
    val indexers: Map<String, IndexerStatsUi> = emptyMap(),
    val providers: Map<String, ProviderStatsUi> = emptyMap(),
)

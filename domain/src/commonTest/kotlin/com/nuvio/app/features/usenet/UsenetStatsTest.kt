package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals

class UsenetStatsTest {
    @Test
    fun pausedAndFailedSearchesDoNotLowerYield() {
        val counts = IndexerCounts()
            .recordSearch(SearchOutcome.PAUSED, 0)
            .recordSearch(SearchOutcome.FAILED, 0)
            .recordSearch(SearchOutcome.ANSWERED, 6)
            .recordSearch(SearchOutcome.ANSWERED, 0)
        assertEquals(SearchYield(50, 6), counts.searchYield())
        assertEquals(20L, counts.recordRequest(RequestOutcome.ANSWERED, 20).averageResponseMs())
    }

    @Test
    fun oneProviderWithTwoAccountsReportsOnlyOneFirstByte() {
        val counts = ProviderCounts(articles = 10, ttfbSessions = 1, ttfbMs = 100)
            .combineSession(ProviderCounts(missing = 10, ttfbSessions = 1, ttfbMs = 200))
            .forSession(true)
        assertEquals(1, counts.failedOpens)
        assertEquals(100L, counts.averageFirstByteMs())
        assertEquals(50.0, counts.completion())
    }
}

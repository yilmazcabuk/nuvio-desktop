package com.nuvio.app.features.plugins

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginCatalogTest {
    @Test
    fun recentRepositoryDoesNotRequireRefresh() {
        val now = 10 * PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS

        assertFalse(
            isPluginRepositoryRefreshDue(
                lastUpdatedEpochMs = now - PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS + 1L,
                nowEpochMs = now,
            ),
        )
    }

    @Test
    fun staleOrUninitializedRepositoryRequiresRefresh() {
        val now = 10 * PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS

        assertTrue(
            isPluginRepositoryRefreshDue(
                lastUpdatedEpochMs = now - PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS,
                nowEpochMs = now,
            ),
        )
        assertTrue(isPluginRepositoryRefreshDue(lastUpdatedEpochMs = 0L, nowEpochMs = now))
    }

    @Test
    fun missingScrapersForceARefreshBeforeExpiry() {
        val repo = PluginRepositoryItem("provider", "Provider", scraperCount = 1, lastUpdated = 100L)
        assertTrue(shouldRefreshRepository(repo, emptyList(), nowEpochMs = 101L))
    }
}

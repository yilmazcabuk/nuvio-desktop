package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogPage
import com.nuvio.app.features.catalog.CatalogPages
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.collection.CollectionSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoadHomeTest {
    @Test
    fun slowFirstCatalogReservesItsPlaceWithoutHidingReadyRowsOrChangingTheFirstBanner() = runTest {
        val release = CompletableDeferred<Unit>()
        val home = loader(this, listOf("slow", "fast", "third", "fourth")) { id ->
            if (id == "slow") release.await()
            listOf(MetaPreview(id, "movie", id))
        }
        home.refresh(emptyList())
        testScheduler.runCurrent()
        val partial = home.uiState.value
        assertTrue(partial.isLoading)
        assertEquals(setOf("slow"), partial.pendingCatalogKeys)
        assertEquals(listOf("fast", "third", "fourth"), partial.sections.map { it.key })
        val firstBanner = partial.heroItems.single()
        release.complete(Unit)
        testScheduler.runCurrent()
        val finished = home.uiState.value
        assertFalse(finished.isLoading)
        assertTrue(finished.hasCatalogResult)
        assertTrue(finished.pendingCatalogKeys.isEmpty())
        assertEquals(listOf("slow", "fast", "third", "fourth"), finished.sections.map { it.key })
        assertEquals(4, finished.heroItems.size)
        assertEquals(firstBanner, finished.heroItems.first())
    }

    @Test
    fun emptyOrFailedCatalogIsConclusiveOnlyAfterRefresh() = runTest {
        for (id in listOf("empty", "failed")) {
            val home = loader(this, listOf(id)) {
                if (id == "failed") error("unavailable")
                emptyList()
            }
            home.applyCurrentSettings()
            assertFalse(home.uiState.value.hasCatalogResult)
            home.refresh(emptyList())
            assertFalse(home.uiState.value.hasCatalogResult)
            testScheduler.runCurrent()
            val state = home.uiState.value
            assertTrue(state.hasCatalogResult)
            assertEquals(id == "failed", state.errorMessage != null)
            assertTrue(state.pendingCatalogKeys.isEmpty())
            home.clear()
            assertFalse(home.uiState.value.hasCatalogResult)
        }
    }

    private fun loader(
        scope: CoroutineScope,
        ids: List<String>,
        fetch: suspend (String) -> List<MetaPreview>,
    ) = LoadHome(
        scope = scope,
        catalog = object : CatalogPages {
            override suspend fun addon(
                manifestUrl: String,
                type: String,
                catalogId: String,
                genre: String?,
                skip: Int?,
                maxItems: Int?,
                forceRefresh: Boolean,
            ): CatalogPage = fetch(catalogId).let { CatalogPage(it, it.size, null) }

            override suspend fun tmdb(source: CollectionSource, page: Int) = error("unused")
            override suspend fun trakt(source: CollectionSource, page: Int) = error("unused")
            override suspend fun server(target: CatalogTarget.Server, skip: Int, limit: Int) = error("unused")
        },
        settings = { HomeCatalogSettingsSnapshot(true, true, false, emptyMap()) },
        collections = { emptyList() },
        addons = { emptyList() },
        buildDefinitions = {
            ids.map { id -> HomeCatalogDefinition(id, id, id, "add-on", "manifest", "movie", id, false, id) }
        },
        today = { "2026-01-01" },
        posterPattern = { "" },
        withPosters = { items, _ -> items },
        reapplyPosters = { items, _ -> items },
        filterReleased = { items, _ -> items },
    )
}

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
    fun completingAnUnrelatedRowDoesNotReshuffleTheBanner() = runTest {
        val second = CompletableDeferred<Unit>()
        val unrelated = CompletableDeferred<Unit>()
        val home = loader(this, listOf("one", "two", "other"), nonHeroKey = "other") { id ->
            if (id == "two") second.await()
            if (id == "other") unrelated.await()
            listOf(MetaPreview(id, "movie", id))
        }
        home.refresh(emptyList())
        testScheduler.runCurrent()
        val preview = home.uiState.value.heroItems.single()
        second.complete(Unit)
        testScheduler.runCurrent()
        val banner = home.uiState.value.heroItems
        assertEquals(preview, banner.first())
        assertEquals(2, banner.size)
        unrelated.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(banner, home.uiState.value.heroItems)
        assertTrue(home.uiState.value.hasCatalogResult)
        assertEquals(3, home.uiState.value.sections.size)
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
        nonHeroKey: String? = null,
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
        settings = {
            val preferences = nonHeroKey?.let { mapOf(it to HomeCatalogPreference("", true, false, 2)) }.orEmpty()
            HomeCatalogSettingsSnapshot(true, true, false, preferences)
        },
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

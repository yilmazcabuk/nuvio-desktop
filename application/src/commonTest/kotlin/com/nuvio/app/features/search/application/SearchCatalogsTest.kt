package com.nuvio.app.features.search.application

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchCatalogsTest {
    @Test
    fun resultsArriveIndependentlyAndSettleInSourceOrderDespitePartialFailure() = runTest {
        val first = CompletableDeferred<String>()
        val search = SearchCatalogs<String>(this)
        val sources = CatalogSources(
            listOf(
                SearchCatalog("first") { _, _ -> first.await() },
                SearchCatalog<String>("unavailable") { _, _ -> error("Offline") },
                SearchCatalog("third") { query, _ -> query },
            ),
        )
        search.search("  Dune ", sources)
        runCurrent()
        assertTrue(search.state.value.isLoading)
        assertEquals(listOf("Dune"), search.state.value.sections)

        first.complete("First")
        runCurrent()
        assertFalse(search.state.value.isLoading)
        assertEquals(listOf("First", "Dune"), search.state.value.sections)
        assertNull(search.state.value.errorMessage)
    }

    @Test
    fun repeatedSearchIsReusedUntilASettingOrRefreshChanges() = runTest {
        val requests = mutableListOf<Boolean>()
        val search = SearchCatalogs<String>(this)
        val catalog = SearchCatalog("id") { query, force ->
            requests.add(force)
            query
        }
        val sources = CatalogSources(listOf(catalog))
        search.search("DUNE", sources)
        runCurrent()
        search.search(" dune ", sources)
        runCurrent()
        val filtered = sources.copy(hideUnreleasedContent = true)
        search.search("dune", filtered)
        runCurrent()
        search.search("dune", filtered, forceRefresh = true)
        runCurrent()
        assertEquals(listOf(false, false, true), requests)
    }

    @Test
    fun newQueryCancelsOlderWorkAndBlankInputClearsResults() = runTest {
        val search = SearchCatalogs<String>(this)
        var cancelled = false
        val source = SearchCatalog("id") { query, _ ->
            if (query == "old") {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
            query
        }
        val sources = CatalogSources(listOf(source))
        search.search("old", sources)
        runCurrent()
        search.search("new", sources)
        runCurrent()
        assertTrue(cancelled)
        assertEquals(listOf("new"), search.state.value.sections)
        search.search("   ", sources)
        assertEquals(SearchState<String>(), search.state.value)
    }

    @Test
    fun pendingManifestsDelayFailureAndFirstSourceErrorWins() = runTest {
        val search = SearchCatalogs<String>(this) { "Translated ${it.message}" }
        val sources = CatalogSources(
            catalogs = listOf(
                SearchCatalog<String>("one") { _, _ -> error("first") },
                SearchCatalog<String>("two") { _, _ -> error("second") },
            ),
            hasPendingManifests = true,
        )
        search.search("movie", sources)
        runCurrent()
        assertTrue(search.state.value.isLoading)
        assertNull(search.state.value.emptyStateReason)
        search.search("movie", sources.copy(hasPendingManifests = false))
        runCurrent()
        assertEquals(SearchEmptyStateReason.RequestFailed, search.state.value.emptyStateReason)
        assertEquals("Translated first", search.state.value.errorMessage)
    }
}

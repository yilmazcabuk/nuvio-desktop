package com.nuvio.app.features.search.application

import com.nuvio.app.features.search.domain.DiscoverCatalog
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
class DiscoverCatalogsTest {
    private data class Catalog(
        override val key: String,
        override val type: String,
        override val genreOptions: List<String> = emptyList(),
        override val genreRequired: Boolean = false,
    ) : DiscoverCatalog

    private val movie = Catalog("movies", "movie")
    private val series = Catalog("shows", "series", listOf("Comedy", "Drama"), genreRequired = true)
    private val sources = CatalogSources(listOf(movie, series, series.copy(key = "alternative")))

    @Test
    fun refreshRestoresSelectionAndExplicitChangesUpdateThePreference() = runTest {
        val saved = mutableListOf<String>()
        val requests = mutableListOf<String>()
        val discover = DiscoverCatalogs(
            scope = this,
            feed = DiscoverFeed<Catalog, String> { catalog, genre, _, force ->
                requests.add("${catalog.key} $genre $force")
                DiscoverPage(listOf(catalog.key))
            },
            loadCatalogKey = { " shows " },
            saveCatalogKey = { saved.add(it) },
        )
        discover.refresh(sources)
        runCurrent()
        assertEquals(listOf("movie", "series"), discover.state.value.typeOptions)
        assertEquals(listOf("shows", "alternative"), discover.state.value.catalogOptions.map { it.key })
        assertEquals("Comedy", discover.state.value.selectedGenre)
        discover.refresh(sources)
        runCurrent()
        discover.selectGenre("Drama")
        runCurrent()
        discover.refresh(sources, forceRefresh = true)
        runCurrent()
        discover.selectCatalog("alternative")
        runCurrent()
        discover.selectType("movie")
        runCurrent()
        assertEquals(listOf("alternative", "movies"), saved)
        assertEquals(
            listOf(
                "shows Comedy false",
                "shows Drama false",
                "shows Drama true",
                "alternative Comedy false",
                "movies null false",
            ),
            requests,
        )
        assertNull(discover.state.value.selectedGenre)
        assertEquals(listOf("movies"), discover.state.value.items)
    }

    @Test
    fun paginationRunsOnceAndRetainsItemsOnFailure() = runTest {
        val requestedSkips = mutableListOf<Int?>()
        val discover = DiscoverCatalogs(
            scope = this,
            feed = DiscoverFeed<Catalog, String> { _, _, previous, _ ->
                requestedSkips.add(previous?.nextSkip)
                if (previous != null) error("Offline")
                DiscoverPage(items = listOf("First page"), nextSkip = 50)
            },
            loadCatalogKey = { null },
            saveCatalogKey = {},
        )
        discover.refresh(sources)
        runCurrent()
        assertTrue(discover.state.value.canLoadMore)
        discover.loadMore()
        discover.loadMore()
        assertTrue(discover.state.value.isLoading)
        runCurrent()
        assertEquals(listOf(null, 50), requestedSkips)
        assertEquals(listOf("First page"), discover.state.value.items)
        assertFalse(discover.state.value.canLoadMore)
        assertEquals(DiscoverEmptyStateReason.RequestFailed, discover.state.value.emptyStateReason)
        assertEquals("Offline", discover.state.value.errorMessage)
    }

    @Test
    fun resetCancelsInFlightWorkAndAllowsTheSameCatalogToReload() = runTest {
        var calls = 0
        var cancelled = false
        val discover = DiscoverCatalogs(
            scope = this,
            feed = DiscoverFeed<Catalog, String> { _, _, _, _ ->
                if (++calls == 1) {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled = true
                    }
                }
                DiscoverPage()
            },
            loadCatalogKey = { null },
            saveCatalogKey = {},
        )
        discover.refresh(sources)
        runCurrent()
        discover.reset()
        runCurrent()
        assertTrue(cancelled)
        assertEquals(DiscoverState<Catalog, String>(), discover.state.value)
        discover.refresh(sources)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(DiscoverEmptyStateReason.NoResults, discover.state.value.emptyStateReason)
    }
}

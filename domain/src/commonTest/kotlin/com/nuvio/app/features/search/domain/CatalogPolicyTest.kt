package com.nuvio.app.features.search.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogPolicyTest {
    @Test
    fun searchRequiresAQueryParameterAndNoOtherRequiredInputs() {
        val search = CatalogParameter("search", required = true)
        assertFalse(emptyList<CatalogParameter>().supportsSearch())
        assertTrue(listOf(search, CatalogParameter("genre")).supportsSearch())
        assertTrue(listOf(search.copy(required = false)).supportsSearch())
        assertFalse(listOf(search, CatalogParameter("country", required = true)).supportsSearch())
    }

    @Test
    fun discoverRequiresDefaultsForMandatoryInputs() {
        val genre = CatalogParameter("genre", required = true, options = listOf("Comedy"))
        assertTrue(emptyList<CatalogParameter>().supportsDiscover())
        assertTrue(listOf(genre, CatalogParameter("skip", required = true), CatalogParameter("search")).supportsDiscover())
        assertFalse(listOf(genre.copy(options = emptyList())).supportsDiscover())
        assertFalse(listOf(CatalogParameter("search", required = true)).supportsDiscover())
        assertFalse(listOf(CatalogParameter("country", required = true)).supportsDiscover())
    }

    @Test
    fun discoverFallsBackToFirstCatalogAndResolvesOnlySupportedGenres() {
        val optional = Catalog("all")
        val required = Catalog("filtered", genreRequired = true)
        val options = listOf(optional, required)
        assertEquals(optional, resolveDiscoverCatalog(options, "unknown", null))
        assertNull(resolveDiscoverCatalog(emptyList<Catalog>(), null, null))
        assertNull(optional.resolveGenreSelection("Unavailable"))
        assertEquals("Drama", required.resolveGenreSelection(null))
        assertEquals("Comedy", required.resolveGenreSelection("Comedy"))
        assertEquals("Drama", required.resolveGenreSelection("Unavailable"))
    }

    private class Catalog(
        override val key: String,
        override val genreRequired: Boolean = false,
    ) : DiscoverCatalog {
        override val type = "movie"
        override val genreOptions = listOf("Drama", "Comedy")
    }
}

package com.nuvio.app.features.search.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchHistoryTest {
    @Test
    fun storedHistoryIsTrimmedAndDeduplicatedBeforeApplyingTheLimit() {
        val queries = (1..12).map { "Title $it" }
        val stored = listOf(" ", "a", "  Title 1 ", "Title 1") + queries
        assertEquals(queries.take(10), normalizeSearchHistory(stored))
    }

    @Test
    fun entriesUseTrimmedCaseSensitiveQueriesAndRejectSingleCharacters() {
        val current = listOf("Dune", "Silo")
        assertEquals(current, recordRecentSearch(current, " x "))
        assertEquals(listOf("Silo", "Dune"), recordRecentSearch(current, " Silo "))
        assertEquals(listOf("dune", "Dune", "Silo"), recordRecentSearch(current, "dune"))
    }
}

package com.nuvio.app.features.search.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchHistoryTest {
    @Test
    fun disabledHistoryHidesStoredQueriesAndIgnoresNewSearches() {
        val store = MemoryStore(listOf(" Dune ", "Dune", "x", "Silo"))
        val history = SearchHistory(store)
        history.ensureLoaded()
        assertTrue(history.enabled.value)
        assertEquals(listOf("Dune", "Silo"), history.uiState.value)

        history.setEnabled(false)
        history.recordSearch("Arrival")
        assertEquals(false, store.enabled)
        assertTrue(history.uiState.value.isEmpty())
        assertEquals(0, store.writes)

        history.setEnabled(true)
        history.recordSearch("Dune")
        assertEquals(0, store.writes)
        history.removeSearch("Dune")
        assertEquals(listOf("Silo"), store.queries)
        assertEquals(1, store.writes)
    }

    @Test
    fun profileChangeReplacesThePreferenceAndAllStoredQueries() {
        val store = MemoryStore(listOf("Dune"))
        val history = SearchHistory(store)
        history.ensureLoaded()
        store.queries = listOf("Silo")
        store.enabled = false
        history.onProfileChanged()
        assertFalse(history.enabled.value)
        assertTrue(history.uiState.value.isEmpty())
        history.setEnabled(true)
        assertEquals(listOf("Silo"), history.uiState.value)
    }

    @Test
    fun onlyCompletedResultsForTheCurrentQueryAreRecorded() {
        val store = MemoryStore()
        val history = SearchHistory(store)
        val match = SearchState(sections = listOf("movie"))
        history.recordResult("Arrival", "Dune", match)
        history.recordResult("Dune", "Dune", match.copy(isLoading = true))
        history.recordResult("Dune", "Dune", match.copy(sections = emptyList()))
        assertEquals(0, store.writes)
        history.recordResult(" Dune ", "Dune", match)
        assertEquals(listOf("Dune"), store.queries)
    }

    private class MemoryStore(
        var queries: List<String> = emptyList(),
        var enabled: Boolean? = null,
    ) : SearchHistoryStore {
        var writes = 0

        override fun loadQueries() = queries

        override fun saveQueries(queries: List<String>) {
            writes++
            this.queries = queries
        }

        override fun loadEnabled() = enabled

        override fun saveEnabled(enabled: Boolean) {
            this.enabled = enabled
        }
    }
}

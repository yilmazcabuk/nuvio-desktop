package com.nuvio.app.features.search.application

import com.nuvio.app.features.search.domain.normalizeSearchHistory
import com.nuvio.app.features.search.domain.recordRecentSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reads and writes the current profile. Changing the preference never deletes its queries. */
interface SearchHistoryStore {
    fun loadQueries(): List<String>
    fun saveQueries(queries: List<String>)
    fun loadEnabled(): Boolean?
    fun saveEnabled(enabled: Boolean)
}

class SearchHistory(private val store: SearchHistoryStore) {
    private val visible = MutableStateFlow<List<String>>(emptyList())
    val uiState: StateFlow<List<String>> = visible.asStateFlow()

    private val recording = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = recording.asStateFlow()

    private var loaded = false
    private var queries: List<String> = emptyList()

    fun ensureLoaded() {
        if (!loaded) onProfileChanged()
    }

    fun onProfileChanged() {
        recording.value = store.loadEnabled() ?: true
        queries = normalizeSearchHistory(store.loadQueries())
        loaded = true
        publish()
    }

    fun setEnabled(enabled: Boolean) {
        ensureLoaded()
        if (recording.value == enabled) return
        recording.value = enabled
        store.saveEnabled(enabled)
        publish()
    }

    /** A completed request can belong to the previous query while the user is still typing. */
    fun recordResult(query: String, lastRequestedQuery: String?, result: SearchState<*>) {
        val normalized = query.trim()
        if (normalized != lastRequestedQuery || result.isLoading || result.sections.isEmpty()) return
        recordSearch(normalized)
    }

    fun recordSearch(query: String) {
        ensureLoaded()
        if (recording.value) update(recordRecentSearch(queries, query))
    }

    fun removeSearch(query: String) {
        ensureLoaded()
        update(queries.filterNot { it == query })
    }

    private fun update(updated: List<String>) {
        if (updated == queries) return
        queries = updated
        publish()
        store.saveQueries(queries)
    }

    private fun publish() {
        visible.value = if (recording.value) queries else emptyList()
    }
}

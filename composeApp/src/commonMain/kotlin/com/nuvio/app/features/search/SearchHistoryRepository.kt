package com.nuvio.app.features.search

import com.nuvio.app.features.search.application.SearchHistory
import com.nuvio.app.features.search.application.SearchHistoryStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val SearchHistoryRepository = SearchHistory(ProfileSearchHistoryStore)

private object ProfileSearchHistoryStore : SearchHistoryStore {
    override fun loadQueries(): List<String> {
        val payload = SearchHistoryStorage.loadPayload()?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching { Json.decodeFromString<List<String>>(payload) }.getOrDefault(emptyList())
    }

    override fun saveQueries(queries: List<String>) =
        SearchHistoryStorage.savePayload(Json.encodeToString(queries))

    override fun loadEnabled(): Boolean? = SearchHistoryStorage.loadEnabled()

    override fun saveEnabled(enabled: Boolean) = SearchHistoryStorage.saveEnabled(enabled)
}

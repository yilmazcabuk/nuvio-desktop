package com.nuvio.app.features.settings

interface SearchableSetting {
    val searchableText: String
}

fun <T : SearchableSetting> settingsSearchResults(query: String, entries: List<T>): List<T> {
    val terms = query
        .trim()
        .lowercase()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }

    if (terms.isEmpty()) return emptyList()

    return entries.filter { entry ->
        terms.all { term -> entry.searchableText.contains(term) }
    }
}

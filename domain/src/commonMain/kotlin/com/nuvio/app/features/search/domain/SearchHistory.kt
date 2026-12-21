package com.nuvio.app.features.search.domain

private const val MAX_RECENT_SEARCHES = 10
private const val MIN_QUERY_LENGTH = 2

fun normalizeSearchHistory(stored: List<String>): List<String> =
    stored.asSequence()
        .map { it.trim() }
        .filter { it.length >= MIN_QUERY_LENGTH }
        .distinct()
        .take(MAX_RECENT_SEARCHES)
        .toList()

fun applySearchHistoryEntry(
    current: List<String>,
    query: String,
    limit: Int = MAX_RECENT_SEARCHES,
): List<String> = buildList {
    add(query)
    current.forEach { existing ->
        if (existing != query && size < limit) add(existing)
    }
}

fun recordRecentSearch(current: List<String>, query: String): List<String> {
    val normalized = query.trim()
    if (normalized.length < MIN_QUERY_LENGTH) return current
    return applySearchHistoryEntry(current, normalized)
}

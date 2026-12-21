package com.nuvio.app.features.servers

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A missing lookup capability falls back to the full index. An empty result is authoritative. */
suspend fun <Library> findServerTitles(
    libraries: List<Library>,
    query: ServerTitleQuery,
    lookup: suspend (Library) -> List<ServerIndexEntry>?,
): List<String>? = coroutineScope {
    val found = libraries.map { library -> async { lookup(library) } }.awaitAll()
    if (found.any { it == null }) return@coroutineScope null
    found.flatMap { verifiedTitleMatches(it.orEmpty(), query) }.distinct()
}

private const val INDEX_PAGE_SIZE = 500

suspend fun loadServerIndex(
    fetchPage: suspend (offset: Int, limit: Int) -> ServerPage<ServerIndexEntry>,
): List<ServerIndexEntry> {
    val entries = mutableListOf<ServerIndexEntry>()
    while (true) {
        val page = fetchPage(entries.size, INDEX_PAGE_SIZE)
        entries += page.items
        val total = page.totalCount
        if (page.items.size < INDEX_PAGE_SIZE || (total != null && entries.size >= total)) return entries
    }
}

package com.nuvio.app.features.trakt

import kotlinx.coroutines.CancellationException

const val HISTORY_PAGE_LIMIT = 1000
private const val MAX_RECENT_EPISODE_HISTORY_ENTRIES = 300

data class TraktHistoryPage<T>(val items: List<T>, val pageCount: Int?)

/**
 * Reads every page of a paged Trakt list. Returns null as soon as a page fails or can't be decoded,
 * so a partial list is never taken for the full one.
 */
suspend fun <T> readAllTraktPages(
    pageLimit: Int,
    fetchPage: suspend (page: Int, limit: Int) -> String,
    decodePage: (String) -> List<T>,
): List<T>? {
    val items = mutableListOf<T>()
    var page = 1
    while (true) {
        val pageItems = try {
            decodePage(fetchPage(page, pageLimit))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return null
        }
        items += pageItems
        if (pageItems.size < pageLimit) return items
        page++
    }
}

/**
 * Walks the recent episode history pages and keeps the newest entry per show. Returns null when a
 * page answers with an error or can't be decoded, so a partial history is never taken for the full one.
 */
suspend fun <T, R : Any> readTraktEpisodeHistory(
    maxPages: Int,
    cutoffMs: Long?,
    fetchPage: suspend (page: Int) -> TraktHistoryPage<T>?,
    mapItem: (item: T, fallbackIndex: Int) -> R?,
    timestamp: (R) -> Long,
    showId: (R) -> String,
): List<R>? {
    val resultsByShow = linkedMapOf<String, R>()
    var fallbackIndex = 0
    var page = 1

    while (page <= maxPages && resultsByShow.size < MAX_RECENT_EPISODE_HISTORY_ENTRIES) {
        val (items, pageCount) = fetchPage(page) ?: return null
        if (items.isEmpty()) break

        var shouldStop = false
        for (item in items) {
            val entry = mapItem(item, fallbackIndex++) ?: continue
            if (cutoffMs != null && timestamp(entry) < cutoffMs) {
                shouldStop = true
                continue
            }
            if (!resultsByShow.containsKey(showId(entry))) {
                resultsByShow[showId(entry)] = entry
            }
            if (resultsByShow.size >= MAX_RECENT_EPISODE_HISTORY_ENTRIES) {
                shouldStop = true
                break
            }
        }

        if (items.size < HISTORY_PAGE_LIMIT || shouldStop || (pageCount != null && page >= pageCount)) break
        page += 1
    }

    return resultsByShow.values.toList()
}

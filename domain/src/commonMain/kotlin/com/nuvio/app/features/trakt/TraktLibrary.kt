package com.nuvio.app.features.trakt

import com.nuvio.app.features.library.LibraryItem

const val TRAKT_WATCHLIST_KEY = "trakt:watchlist"
const val TRAKT_PERSONAL_LIST_PREFIX = "trakt:list:"

data class TraktLibraryList(
    val key: String,
    val title: String,
    val isWatchlist: Boolean,
    val traktListId: Long? = null,
    val slug: String? = null,
    val description: String? = null,
    val privacy: String? = null,
    val sortBy: String? = null,
    val sortHow: String? = null,
) {
    val pathId: String? get() = traktListId?.toString() ?: slug
}

fun traktWatchlist(title: String) = TraktLibraryList(
    key = TRAKT_WATCHLIST_KEY,
    title = title,
    isWatchlist = true,
    sortBy = "rank",
    sortHow = "asc",
)

data class TraktLibraryState(
    val listTabs: List<TraktLibraryList> = emptyList(),
    val entriesByList: Map<String, List<LibraryItem>> = emptyMap(),
    val allItems: List<LibraryItem> = emptyList(),
    val membershipByContent: Map<String, Set<String>> = emptyMap(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

fun TraktLibraryState.membershipFor(item: LibraryItem): Map<String, Boolean> {
    val membership = membershipByContent[traktLibraryKey(item.id, item.type)].orEmpty()
    return listTabs.associate { tab -> tab.key to (tab.key in membership) }
}

/** A null personal list ID targets the standard watchlist. */
data class TraktLibraryChange(val personalListId: String?, val add: Boolean)

fun traktLibraryChanges(
    current: Map<String, Boolean>,
    desired: Map<String, Boolean>,
): List<TraktLibraryChange> = (current.keys + desired.keys).mapNotNull { key ->
    val add = desired[key] == true
    if ((current[key] == true) == add) return@mapNotNull null
    when {
        key == TRAKT_WATCHLIST_KEY -> TraktLibraryChange(null, add)
        key.startsWith(TRAKT_PERSONAL_LIST_PREFIX) -> key.removePrefix(TRAKT_PERSONAL_LIST_PREFIX)
            .takeIf { it.isNotBlank() }?.let { TraktLibraryChange(it, add) }
        else -> null
    }
}

fun orderTraktLibraryItems(items: List<LibraryItem>, watchlist: Boolean): List<LibraryItem> =
    if (watchlist) items.sortedByDescending { it.savedAtEpochMs }
    else items.sortedWith(compareBy<LibraryItem> { it.traktRank ?: Int.MAX_VALUE }.thenByDescending { it.savedAtEpochMs })

fun traktLibraryItemId(
    ids: TraktIdentifierSet?,
    listItemId: Long?,
    type: String,
    title: String?,
    year: Int?,
): String? {
    val fallback = when {
        ids?.trakt != null -> "trakt:${ids.trakt}"
        listItemId != null -> "trakt-item:$listItemId"
        !title.isNullOrBlank() -> "$type:${title.lowercase()}:${year ?: 0}"
        else -> null
    } ?: return null
    return normalizeTraktContentId(ids, fallback).takeIf { it.isNotBlank() }
}

fun traktLibraryAddAccepted(added: Int, existing: Int): Boolean = added > 0 || existing > 0

fun applyOptimisticMembershipChanges(
    state: TraktLibraryState,
    item: LibraryItem,
    desiredMembership: Map<String, Boolean>,
    now: () -> Long,
): TraktLibraryState {
    if (state.listTabs.isEmpty()) return state

    val contentKey = traktLibraryKey(item.id, item.type)
    val currentMembership = state.membershipByContent[contentKey].orEmpty()
    val updatedEntriesByList = state.entriesByList.toMutableMap()
    val keys = (currentMembership + desiredMembership.keys).distinct()

    keys.forEach { listKey ->
        val before = currentMembership.contains(listKey)
        val after = desiredMembership[listKey] == true
        if (before == after) return@forEach

        if (after) {
            val resolvedItem = resolveOptimisticItem(state, item, now)
            updatedEntriesByList[listKey] = listOf(resolvedItem) +
                updatedEntriesByList[listKey].orEmpty().filterNot {
                    allContentKeys(it).contains(contentKey)
                }
        } else {
            updatedEntriesByList[listKey] = updatedEntriesByList[listKey].orEmpty().filterNot {
                allContentKeys(it).contains(contentKey)
            }
        }
    }

    return buildTraktLibrary(
        listTabs = state.listTabs,
        entriesByList = updatedEntriesByList,
    )
}

private fun resolveOptimisticItem(
    state: TraktLibraryState,
    item: LibraryItem,
    now: () -> Long,
): LibraryItem {
    val itemKey = traktLibraryKey(item.id, item.type)
    val existing = state.allItems.firstOrNull {
        allContentKeys(it).contains(itemKey)
    }
    val base = existing ?: item
    val savedAt = base.savedAtEpochMs.takeIf { it > 0L }
        ?: item.savedAtEpochMs.takeIf { it > 0L }
        ?: now()

    return base.copy(savedAtEpochMs = savedAt)
}

fun buildTraktLibrary(
    listTabs: List<TraktLibraryList>,
    entriesByList: Map<String, List<LibraryItem>>,
): TraktLibraryState {
    val normalizedEntriesByList = linkedMapOf<String, List<LibraryItem>>()
    listTabs.forEach { tab ->
        normalizedEntriesByList[tab.key] = entriesByList[tab.key].orEmpty()
    }

    val membershipByContent = mutableMapOf<String, MutableSet<String>>()
    normalizedEntriesByList.forEach { (listKey, entries) ->
        entries.forEach { entry ->
            allContentKeys(entry).forEach { key ->
                membershipByContent
                    .getOrPut(key) { mutableSetOf() }
                    .add(listKey)
            }
        }
    }

    val entriesWithMembership = normalizedEntriesByList.mapValues { (_, entries) ->
        entries.map { entry ->
            entry.copy(listKeys = membershipByContent[traktLibraryKey(entry.id, entry.type)].orEmpty())
        }
    }

    val allItemsByContent = linkedMapOf<String, LibraryItem>()
    entriesWithMembership.values
        .flatten()
        .sortedByDescending { it.savedAtEpochMs }
        .forEach { entry ->
            val key = traktLibraryKey(entry.id, entry.type)
            allItemsByContent[key] = entry.copy(listKeys = membershipByContent[key].orEmpty())
        }

    return TraktLibraryState(
        listTabs = listTabs,
        entriesByList = entriesWithMembership,
        allItems = allItemsByContent.values.toList().sortedByDescending { it.savedAtEpochMs },
        membershipByContent = membershipByContent.mapValues { it.value.toSet() },
        isLoading = false,
        hasLoaded = true,
        errorMessage = null,
    )
}

fun traktLibraryKey(itemId: String, itemType: String): String {
    val parsed = parseTraktIds(itemId)
    val normalizedId = normalizeTraktContentId(parsed, fallback = itemId.trim())
    val stableId = normalizedId.ifBlank { itemId.trim() }
    return "${traktLibraryType(itemType)}:$stableId"
}

private fun allContentKeys(entry: LibraryItem): Set<String> {
    val type = traktLibraryType(entry.type)
    val keys = mutableSetOf(traktLibraryKey(entry.id, entry.type))
    entry.imdbId?.takeIf { it.isNotBlank() }?.let { keys.add("$type:$it") }
    entry.tmdbId?.let { keys.add("$type:tmdb:$it") }
    entry.traktId?.let { keys.add("$type:trakt:$it") }
    return keys
}

fun traktLibraryMutationIds(item: LibraryItem): TraktIds {
    val parsed = parseTraktIds(item.id)

    return TraktIds(
        imdb = item.imdbId ?: parsed.imdb,
        tmdb = item.tmdbId ?: parsed.tmdb,
        trakt = item.traktId ?: parsed.trakt,
    )
}

fun traktLibraryType(type: String): String {
    val normalized = type.trim().lowercase()
    return when (normalized) {
        "movie", "film" -> "movie"
        "tv", "show", "series", "tvshow" -> "series"
        else -> normalized
    }
}

fun traktLibraryYear(releaseInfo: String?): Int? {
    if (releaseInfo.isNullOrBlank()) return null
    val yearText = Regex("(19|20)\\d{2}").find(releaseInfo)?.value ?: return null
    return yearText.toIntOrNull()
}

fun toggledTraktWatchlistMembership(
    currentMembership: Map<String, Boolean>,
    watchlistKey: String,
): Map<String, Boolean> = currentMembership.toMutableMap().apply {
    this[watchlistKey] = currentMembership[watchlistKey] != true
}

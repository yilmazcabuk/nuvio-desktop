package com.nuvio.app.features.mdblist

import co.touchlab.kermit.Logger

internal class MdbListLibraryRemote(private val api: MdbListApiClient, private val scope: MdbListAuthScope) : MdbListCatalog {
    suspend fun synchronize(
        previous: MdbListLibrarySnapshot?,
        accountId: Long,
        now: Long,
        reloadItems: Boolean = false,
    ) = MdbListLibrarySync(this).synchronize(previous, accountId, now, reloadItems)

    override suspend fun userLists(accountId: Long): MdbListOwnedLists {
        val userLists = api.get("/lists/user", mapOf("unified" to "false", "sort" to "ranked"), scope).body
        val lists = decodeMdbListLibraryLists(userLists, accountId)
        val dynamicLists = decodeMdbListDynamicLists(userLists, accountId)
        return MdbListOwnedLists(lists, dynamicLists)
    }

    override suspend fun externalLists() =
        decodeMdbListExternalLists(api.get("/external/lists/user", emptyMap(), scope).body)

    override suspend fun likedLists(accountId: Long, offset: Int): MdbListPage<MdbListLikedList> {
        val query = mapOf("limit" to "100", "offset" to offset.toString())
        return decodeMdbListLikedLists(api.get("/lists/liked", query, scope).body, accountId)
    }

    override suspend fun listItems(key: String) = items(key)
    override fun retryAfterFailure(error: Exception) = (error as? MdbListApiException)?.retryAtEpochMs != null
    override fun reportFailure(label: String, error: Exception) {
        log.w(error) { "$label lists sync failed" }
    }

    // Without a sort, MDBList returns the list in the sort order its owner saved on mdblist.com.
    suspend fun items(key: String, sort: String? = null, order: String = "asc"): List<MdbListLibraryItem> {
        val path = mdbListLibraryItemsPath(key)
        val initial = mapOf("limit" to "1000", "unified" to "true") +
            if (sort == null) mapOf("append_to_response" to "poster,description,genres")
            else mapOf("sort" to sort, "order" to order)
        var query = initial
        val visited = mutableSetOf<Map<String, String>>()
        val items = mutableListOf<MdbListLibraryItem>()
        repeat(1_000) {
            if (!visited.add(query)) throw MdbListDecodingException()
            val response = api.get(path, query, scope)
            val page = decodeMdbListLibraryPage(response.body)
            items += page.items
            val nextCursor = page.nextCursor ?: response.header("X-Next-Cursor")?.takeIf { it.isNotBlank() }
            query = when {
                nextCursor != null -> initial + ("cursor" to nextCursor)
                page.nextOffset != null -> initial + ("offset" to page.nextOffset.toString())
                response.header("X-Has-More").equals("true", ignoreCase = true) -> throw MdbListDecodingException()
                else -> return items.distinctBy { it.key }
            }
        }
        throw MdbListDecodingException()
    }
}

private val log = Logger.withTag("MdbListLibraryRemote")

internal fun mdbListLibraryItemsPath(key: String): String = when {
    key == MDBLIST_WATCHLIST_KEY -> "/watchlist/items"
    key.startsWith(MDBLIST_EXTERNAL_LIST_KEY_PREFIX) -> "/external/lists/${mdbListExternalListId(key)}/items"
    key.startsWith(MDBLIST_DYNAMIC_LIST_KEY_PREFIX) -> "/lists/${mdbListPrefixedListId(key, MDBLIST_DYNAMIC_LIST_KEY_PREFIX)}/items"
    key.startsWith(MDBLIST_LIKED_LIST_KEY_PREFIX) -> "/lists/${mdbListPrefixedListId(key, MDBLIST_LIKED_LIST_KEY_PREFIX)}/items"
    else -> "/lists/${mdbListPersonalListId(key)}/items"
}

internal fun mdbListExternalListId(key: String): Long = mdbListPrefixedListId(key, MDBLIST_EXTERNAL_LIST_KEY_PREFIX)

/** External, dynamic and liked lists are read-only: items are never added to or removed from them. */
internal fun isMdbListReadOnlyListKey(key: String): Boolean =
    key.startsWith(MDBLIST_EXTERNAL_LIST_KEY_PREFIX) || key.startsWith(MDBLIST_DYNAMIC_LIST_KEY_PREFIX) ||
        key.startsWith(MDBLIST_LIKED_LIST_KEY_PREFIX)

private fun mdbListPrefixedListId(key: String, prefix: String): Long =
    requireNotNull(key.removePrefix(prefix).toLongOrNull()?.takeIf { it > 0 }) { "Invalid MDBList list" }

internal fun mdbListPersonalListId(key: String): Long {
    require(key.startsWith(MDBLIST_LIST_KEY_PREFIX)) { "Invalid MDBList list" }
    return requireNotNull(key.removePrefix(MDBLIST_LIST_KEY_PREFIX).toLongOrNull()?.takeIf { it > 0 }) { "Invalid MDBList list" }
}

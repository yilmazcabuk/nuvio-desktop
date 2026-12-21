package com.nuvio.app.features.mdblist

import kotlinx.coroutines.CancellationException

data class MdbListOwnedLists(
    val personal: List<MdbListLibraryList>,
    val dynamic: List<MdbListDynamicList>,
)

interface MdbListCatalog {
    suspend fun userLists(accountId: Long): MdbListOwnedLists
    suspend fun externalLists(): List<MdbListExternalList>
    suspend fun likedLists(accountId: Long, offset: Int): MdbListPage<MdbListLikedList>
    suspend fun listItems(key: String): List<MdbListLibraryItem>
    fun retryAfterFailure(error: Exception): Boolean
    fun reportFailure(label: String, error: Exception)
}

class MdbListLibrarySync(private val remote: MdbListCatalog) {
    /**
     * [reloadItems] downloads unchanged lists too: changing only a list's saved sort order on
     * mdblist.com does not change its update time.
     */
    suspend fun synchronize(
        previous: MdbListLibrarySnapshot?,
        accountId: Long,
        now: Long,
        reloadItems: Boolean = false
    ): MdbListLibrarySnapshot {
        val (lists, dynamicLists) = remote.userLists(accountId)
        val items = linkedMapOf(MDBLIST_WATCHLIST_KEY to remote.listItems(MDBLIST_WATCHLIST_KEY))
        val reuseItems = !reloadItems && previous?.itemsOrder == MDBLIST_ITEMS_ORDER
        val previousUpdatedAt = previous?.lists.orEmpty().associate { it.key to it.updatedAt } +
            previous?.dynamicLists.orEmpty().associate { it.key to it.updatedAt }
        val addedOrders = previous?.addedOrders.orEmpty().toMutableMap().apply { remove(MDBLIST_WATCHLIST_KEY) }
        val hidden = previous?.hiddenListKeys.orEmpty()
        for ((key, updatedAt) in lists.map { it.key to it.updatedAt } + dynamicLists.map { it.key to it.updatedAt }) {
            // Hidden lists are not shown anywhere, so skip downloading their items.
            if (key in hidden) {
                addedOrders.remove(key)
                continue
            }
            items[key] = cachedOrFetched(previous, key, updatedAt, previousUpdatedAt[key], reuseItems, addedOrders)
        }
        val externalLists = synchronizeOptional("External", previous, previous?.externalLists.orEmpty(), hidden, reuseItems,
            items, addedOrders) { remote.externalLists() }
        val likedLists = synchronizeOptional("Liked", previous, previous?.likedLists.orEmpty(), hidden, reuseItems,
            items, addedOrders) { likedLists(accountId) }
        val snapshot = MdbListLibrarySnapshot(lists, items, now, addedOrders = addedOrders.filterKeys { it in items },
            externalLists = externalLists, itemsOrder = MDBLIST_ITEMS_ORDER, dynamicLists = dynamicLists,
            likedLists = likedLists)
        // Drop hidden keys of lists that were deleted in MDBList.
        return snapshot.copy(hiddenListKeys = hidden intersect snapshot.tabs().mapTo(mutableSetOf()) { it.key })
    }

    // External and liked lists are optional extras: if MDBList cannot serve them, keep the cached
    // copy instead of blocking the watchlist and the user's own lists.
    private suspend fun <T : MdbListReadOnlyList> synchronizeOptional(
        label: String,
        previous: MdbListLibrarySnapshot?,
        previousLists: List<T>,
        hidden: Set<String>,
        reuseItems: Boolean,
        items: MutableMap<String, List<MdbListLibraryItem>>,
        addedOrders: MutableMap<String, Map<String, List<MdbListLibraryOrderItem>>>,
        fetchLists: suspend () -> List<T>
    ): List<T> {
        val fetched = linkedMapOf<String, List<MdbListLibraryItem>>()
        val synchronized = try {
            val lists = fetchLists()
            val previousUpdatedAt = previousLists.associate { it.key to it.updatedAt }
            for (list in lists) {
                if (list.key in hidden) {
                    addedOrders.remove(list.key)
                    continue
                }
                fetched[list.key] = cachedOrFetched(previous, list.key, list.updatedAt, previousUpdatedAt[list.key],
                    reuseItems, addedOrders)
            }
            lists
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (remote.retryAfterFailure(error)) throw error
            remote.reportFailure(label, error)
            val cachedItems = previous?.itemsByList.orEmpty()
            // Hidden lists have no cached items but must stay listed so they remain hidden.
            previousLists.filter { it.key in cachedItems || it.key in hidden }
                .onEach { list -> cachedItems[list.key]?.let { fetched[list.key] = it } }
        }
        items += fetched
        return synchronized
    }

    private suspend fun likedLists(accountId: Long): List<MdbListLikedList> {
        val lists = mutableListOf<MdbListLikedList>()
        var offset = 0
        repeat(100) {
            val page = remote.likedLists(accountId, offset)
            lists += page.items
            offset = page.nextOffset ?: return lists.distinctBy { it.id }
        }
        throw MdbListDecodingException()
    }

    private suspend fun cachedOrFetched(
        previous: MdbListLibrarySnapshot?,
        key: String,
        updatedAt: String?,
        previousUpdatedAt: String?,
        reuseItems: Boolean,
        addedOrders: MutableMap<String, Map<String, List<MdbListLibraryOrderItem>>>
    ): List<MdbListLibraryItem> {
        val cached = previous?.itemsByList?.get(key)
        val unchanged = previous?.invalidated != true && updatedAt != null && previousUpdatedAt == updatedAt
        if (!unchanged || cached == null) addedOrders.remove(key)
        return if (unchanged && reuseItems && cached != null) cached else remote.listItems(key)
    }
}

package com.nuvio.app.features.mdblist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class MdbListLibrarySyncTest {
    private class Catalog : MdbListCatalog {
        val hidden = MdbListLibraryList(1, "Hidden", false)
        val visible = MdbListLibraryList(2, "Visible", false, updatedAt = "same")
        val calls = mutableListOf<String>()
        var rateLimited = false
        override suspend fun userLists(accountId: Long) = MdbListOwnedLists(listOf(hidden, visible), emptyList())
        override suspend fun externalLists(): List<MdbListExternalList> = error("offline")
        override suspend fun likedLists(accountId: Long, offset: Int) = MdbListPage<MdbListLikedList>(emptyList())
        override suspend fun listItems(key: String): List<MdbListLibraryItem> {
            calls += key
            return emptyList()
        }
        override fun retryAfterFailure(error: Exception) = rateLimited
        override fun reportFailure(label: String, error: Exception) = Unit
    }

    @Test
    fun preservesOptionalListsOnFailureButPropagatesRateLimitsAndNeverDownloadsHiddenItems() = runTest {
        val catalog = Catalog()
        val sync = MdbListLibrarySync(catalog)
        val external = MdbListExternalList(7, "Saved")
        val previous = MdbListLibrarySnapshot(
            lists = listOf(catalog.hidden, catalog.visible),
            itemsOrder = MDBLIST_ITEMS_ORDER,
            itemsByList = mapOf(catalog.visible.key to emptyList(), external.key to emptyList()),
            externalLists = listOf(external),
            hiddenListKeys = setOf(catalog.hidden.key, "deleted"),
        )
        val result = sync.synchronize(previous, 1, 2)
        assertEquals(listOf(MDBLIST_WATCHLIST_KEY), catalog.calls)
        assertEquals(setOf(catalog.hidden.key), result.hiddenListKeys)
        assertEquals(listOf(external), result.externalLists)
        assertTrue(external.key in result.itemsByList)
        catalog.rateLimited = true
        assertFailsWith<IllegalStateException> { sync.synchronize(result, 1, 3, reloadItems = true) }
        assertEquals(catalog.visible.key, catalog.calls.last())
    }
}

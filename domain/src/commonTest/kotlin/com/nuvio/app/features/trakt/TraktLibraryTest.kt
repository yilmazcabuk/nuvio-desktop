package com.nuvio.app.features.trakt

import com.nuvio.app.features.library.LibraryItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktLibraryTest {
    private val watchlist = traktWatchlist("Watchlist")
    private val personal = TraktLibraryList("trakt:list:77", "Favourites", false, traktListId = 77)
    private val item = LibraryItem(
        id = "tt42",
        name = "Show",
        type = "series",
        traktId = 23,
        tmdbId = 54,
        savedAtEpochMs = 777L,
    )

    @Test
    fun indexesMembershipAcrossAliasesAndLimitsProjectionToVisibleTabs() {
        val state = buildTraktLibrary(
            listOf(watchlist, personal),
            mapOf(watchlist.key to listOf(item), "unknown" to listOf(item.copy(id = "other"))),
        )
        assertEquals(listOf(watchlist.key, personal.key), state.entriesByList.keys.toList())
        assertEquals(setOf(watchlist.key), state.allItems.single().listKeys)
        val expected = mapOf(watchlist.key to true, personal.key to false)
        assertEquals(expected, state.membershipFor(item.copy(id = "tmdb:54", type = "TV")))
        assertEquals(expected, state.membershipFor(item.copy(id = "trakt:23", type = "show")))
        assertEquals(expected, state.membershipFor(item.copy(id = "tt42:1:3")))
        assertFalse(state.membershipFor(item.copy(type = "movie")).values.any { it })
    }

    @Test
    fun optimisticMoveRetainsExistingMetadataAndSavedTime() {
        val state = buildTraktLibrary(listOf(watchlist, personal), mapOf(watchlist.key to listOf(item)))
        val updated = applyOptimisticMembershipChanges(
            state,
            item.copy(id = "tmdb:54", name = "", savedAtEpochMs = 0L),
            mapOf(personal.key to true),
        ) { error("Existing item already has a saved time") }
        assertEquals(item.copy(listKeys = setOf(personal.key)), updated.allItems.single())
        assertTrue(updated.entriesByList.getValue(watchlist.key).isEmpty())
        assertEquals(setOf(watchlist.key), state.allItems.single().listKeys)
    }

    @Test
    fun membershipMutationsSkipUnknownKeysAndRemoveOmittedLists() {
        val changes = traktLibraryChanges(
            current = mapOf(personal.key to true, "trakt:list:kept" to true),
            desired = mapOf(watchlist.key to true, "trakt:list:kept" to true, "wrong" to true, "trakt:list:" to true),
        )
        assertEquals(listOf(TraktLibraryChange("77", false), TraktLibraryChange(null, true)), changes)
        assertTrue(traktLibraryAddAccepted(0, 1))
        assertFalse(traktLibraryAddAccepted(0, 0))
    }

    @Test
    fun ranksWatchlistByRecencyAndPersonalListsByRankThenRecency() {
        val ranked = item.copy(id = "first", traktRank = 1)
        val newer = item.copy(id = "second", traktRank = 1, savedAtEpochMs = 800L)
        val unranked = item.copy(id = "third", savedAtEpochMs = 900L)
        val input = listOf(ranked, unranked, newer)
        assertEquals(listOf(unranked, newer, ranked), orderTraktLibraryItems(input, true))
        assertEquals(listOf(newer, ranked, unranked), orderTraktLibraryItems(input, false))
    }

    @Test
    fun preservesIdentifierAndReleaseYearFallbackRules() {
        assertEquals(TraktIds(trakt = 23, tmdb = 54, imdb = "tt42"), traktLibraryMutationIds(item))
        assertEquals("trakt-item:7", traktLibraryItemId(null, 7L, "movie", "Title", 1998))
        assertEquals("movie:title:1998", traktLibraryItemId(null, null, "movie", "Title", 1998))
        assertNull(traktLibraryItemId(null, null, "series", null, null))
        assertEquals(1998, traktLibraryYear("1998–2000"))
        assertNull(traktLibraryYear("1800"))
    }
}

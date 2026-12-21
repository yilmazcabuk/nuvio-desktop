package com.nuvio.app.features.trakt

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TraktProgressPagesTest {
    private fun decodeList(payload: String): List<String> = payload.split(",").filter { it.isNotBlank() }

    @Test
    fun `reads every page until a short one`() = runTest {
        val pages = mapOf(1 to "a,b", 2 to "c,d", 3 to "e")

        val items = readAllTraktPages(
            pageLimit = 2,
            fetchPage = { page, _ -> pages.getValue(page) },
            decodePage = ::decodeList,
        )

        assertEquals(listOf("a", "b", "c", "d", "e"), items)
    }

    @Test
    fun `a failed page drops the whole list`() = runTest {
        val items = readAllTraktPages(
            pageLimit = 2,
            fetchPage = { page, _ -> if (page == 1) "a,b" else error("HTTP 503") },
            decodePage = ::decodeList,
        )

        assertNull(items)
    }

    @Test
    fun `an undecodable page drops the whole list`() = runTest {
        val items = readAllTraktPages(
            pageLimit = 2,
            fetchPage = { _, _ -> "not json" },
            decodePage = { payload -> if (payload == "not json") error("bad payload") else decodeList(payload) },
        )

        assertNull(items)
    }

    @Test
    fun retainsNewestEntryForEachShowWithinCutoff() = runTest {
        val entries = readTraktEpisodeHistory(
            maxPages = 3,
            cutoffMs = 10L,
            fetchPage = { TraktHistoryPage(listOf("a" to 20L, "a" to 19L, "b" to 10L, "c" to 9L), null) },
            mapItem = { item, _ -> item },
            timestamp = { it.second },
            showId = { it.first },
        )
        assertEquals(listOf("a" to 20L, "b" to 10L), entries)
    }
}

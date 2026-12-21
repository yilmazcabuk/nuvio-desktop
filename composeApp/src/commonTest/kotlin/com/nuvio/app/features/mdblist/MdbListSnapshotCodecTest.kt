package com.nuvio.app.features.mdblist

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MdbListSnapshotCodecTest {
    @Test
    fun loadsOldRowsWithOmittedDefaultsAndPreservesNestedOrdersAcrossRoundTrips() {
        val old = """
            {
                "accountId":7,
                "watched":[{"type":"MOVIE","media":{"ids":{"imdb":"tt1"}},"watchedAt":"2026-01-01T00:00:00Z"}],
                "invalidatedBuckets":["RATINGS"],
                "library":{
                    "lists":[{"id":3,"name":"Mine","private":false,"mediaType":"SHOW"}],
                    "addedOrders":{"items":{"asc":[{"type":"MOVIE","ids":{"tmdb":2}}]}},
                    "likedLists":[{"id":14,"name":"Favorites"}]
                }
            }
        """.trimIndent()
        val snapshot = MdbListSnapshotCodec.decode(old)
        assertEquals(MdbListItemType.MOVIE, snapshot.watched.single().type)
        assertEquals(setOf(MdbListSyncBucket.RATINGS), snapshot.invalidatedBuckets)
        val library = requireNotNull(snapshot.library)
        assertEquals(MdbListItemType.SHOW, library.lists.single().mediaType)
        assertEquals("Favorites", library.likedLists.single().name)
        assertEquals(2L, library.addedOrders.getValue("items").getValue("asc").single().ids.tmdb)
        assertEquals(snapshot, MdbListSnapshotCodec.decode(MdbListSnapshotCodec.encode(snapshot)))
    }

    @Test
    fun unknownBucketCannotSilentlyClearPendingInvalidations() {
        assertFailsWith<IllegalArgumentException> {
            MdbListSnapshotCodec.decode("""{"accountId":4,"invalidatedBuckets":["MISSING"]}""")
        }
    }
}

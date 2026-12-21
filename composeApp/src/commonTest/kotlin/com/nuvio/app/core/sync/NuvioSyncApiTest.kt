package com.nuvio.app.core.sync

import com.nuvio.app.features.library.sync.LibraryDeltaSyncItem
import com.nuvio.app.features.library.sync.LibrarySyncItem
import com.nuvio.app.features.watching.sync.WatchProgressDeltaSyncEntry
import com.nuvio.app.features.watching.sync.WatchProgressSyncEntry
import com.nuvio.app.features.watching.sync.WatchedDeltaSyncItem
import com.nuvio.app.features.watching.sync.WatchedSyncItem
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NuvioSyncApiTest {
    @Test
    fun selectsTheRequestedProfileAndResourceCursor() = runBlocking {
        val overview = """
            {"profiles":[
              {"profile_index":1, "library_event_id":100},
              {"profile_index":2, "library_event_id":4, "watched_items_event_id":8, "watch_progress_event_id":12}
            ]}
        """.trimIndent()
        for ((resource, expected) in listOf(
            NuvioSyncResource.Library to 4L,
            NuvioSyncResource.Watched to 8L,
            NuvioSyncResource.Progress to 12L,
        )) {
            val api = NuvioSyncApi(resource) { method, path, body ->
                assertEquals("GET", method)
                assertEquals("/v1/sync/overview", path)
                assertNull(body)
                overview
            }
            assertEquals(expected, api.cursor(2))
        }
    }

    @Test
    fun decodesSnapshotsAndNestedDeltas() = runBlocking {
        val library = """{"content_id":"tt1","content_type":"movie","added_at":123,"status":"planned"}"""
        val watched = """{"content_id":"tt2","content_type":"movie","watched_at":456}"""
        val progress = """
            {"progress_key":"tt3:1:2","content_id":"tt3","content_type":"series","video_id":"v",
             "season":1,"episode":2,"position":24000,"duration":75000,"last_watched":789}
        """.trimIndent()
        fun api(resource: NuvioSyncResource) = NuvioSyncApi(resource) { method, path, body ->
            assertEquals("GET", method)
            assertNull(body)
            val delta = "deltas?since_event_id=9&limit=500"
            when (path.removePrefix("/v1/sync/profiles/3/")) {
                "library" -> """{"items":[$library],"cursor":10}"""
                "watched" -> """{"items":[$watched],"cursor":11}"""
                "watch-progress" -> """{"entries":[$progress],"cursor":12}"""
                "library/$delta" -> """{"events":[{"event_id":10,"operation":"upsert","item":$library}]}"""
                "watched/$delta" -> """{"events":[{"event_id":11,"operation":"delete","item":$watched}]}"""
                "watch-progress/$delta" -> """{"events":[{"event_id":12,"operation":"upsert","entry":$progress}]}"""
                else -> error("Unexpected path $path")
            }
        }
        val libraryApi = api(NuvioSyncResource.Library)
        assertEquals(123L, libraryApi.snapshot<LibrarySyncItem>(3).single().addedAt)
        assertEquals("tt1", libraryApi.deltas<LibraryDeltaSyncItem>(3, 9, 500).single().contentId)
        val watchedApi = api(NuvioSyncResource.Watched)
        assertEquals(456L, watchedApi.snapshot<WatchedSyncItem>(3).single().watchedAt)
        assertEquals("delete", watchedApi.deltas<WatchedDeltaSyncItem>(3, 9, 500).single().operation)
        val progressApi = api(NuvioSyncResource.Progress)
        assertEquals("tt3:1:2", progressApi.snapshot<WatchProgressSyncEntry>(3).single().progressKey)
        val event = progressApi.deltas<WatchProgressDeltaSyncEntry>(3, 9, 500).single()
        assertEquals(12L, event.eventId)
        assertEquals(24_000L, event.position)
    }

    @Test
    fun batchesUpsertsAndUsesFullWatchedRowsForDeletion() = runBlocking {
        val batches = mutableListOf<Int>()
        val watched = NuvioSyncApi(NuvioSyncResource.Watched) { method, path, body ->
            assertEquals("POST", method)
            assertEquals("/v1/sync/profiles/2/watched/delete", path)
            val items = requireNotNull(body).jsonObject.getValue("items").jsonArray
            batches += items.size
            assertEquals("movie", items.first().jsonObject.getValue("content_type").jsonPrimitive.content)
            assertEquals("123", items.first().jsonObject.getValue("watched_at").jsonPrimitive.content)
            "{}"
        }
        watched.mutate(2, List(501) { WatchedSyncItem("tt$it", "movie", watchedAt = 123) }, delete = true)
        assertEquals(listOf(500, 1), batches)

        val progress = NuvioSyncApi(NuvioSyncResource.Progress) { method, path, body ->
            assertEquals("PUT", method)
            assertEquals("/v1/sync/profiles/2/watch-progress", path)
            val entry = requireNotNull(body).jsonObject.getValue("entries").jsonArray.single().jsonObject
            assertEquals("tt1:2:3", entry.getValue("progress_key").jsonPrimitive.content)
            "{}"
        }
        progress.mutate(2, listOf(WatchProgressSyncEntry("tt1", "series", "v", progressKey = "tt1:2:3")))
    }

    @Test
    fun deletesUseOneEncodedPathSegmentPerDistinctKey() = runBlocking {
        val paths = mutableListOf<String>()
        for (resource in listOf(NuvioSyncResource.Library, NuvioSyncResource.Progress)) {
            val api = NuvioSyncApi(resource) { method, path, body ->
                assertEquals("DELETE", method)
                assertNull(body)
                paths += path
                ""
            }
            api.deleteByKey(4, listOf("provider/title", "provider/title"))
        }
        assertEquals(
            listOf("/v1/sync/profiles/4/library/provider%2Ftitle", "/v1/sync/profiles/4/watch-progress/provider%2Ftitle"),
            paths,
        )
    }
}

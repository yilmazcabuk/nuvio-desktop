package com.nuvio.app.features.tracking

import com.nuvio.app.features.home.PosterShape
import com.nuvio.app.features.library.LibraryStoragePayloadCodec
import com.nuvio.app.features.simkl.StoredSimklLibraryEntry
import com.nuvio.app.features.simkl.toDomain
import com.nuvio.app.features.simkl.toWire
import com.nuvio.app.features.simkl.SimklListStatus
import com.nuvio.app.features.watched.StoredWatchedPayload
import com.nuvio.app.features.watchprogress.WatchProgressCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class TrackingStorageCompatibilityTest {
    @Test
    fun readsStoredHistoryAndPreservesOpaqueKeys() {
        val payload = """{"entries":[{"contentType":"series","parentMetaId":"tt1","parentMetaType":"series",
            "videoId":"v","title":"Title","lastPositionMs":4200,"durationMs":100000,
            "lastUpdatedEpochMs":33,"excludedNextUpSeasons":[0,3],"progressKey":"server-key"}]}"""
        val entry = WatchProgressCodec.decodeEntries(payload).single()
        assertEquals(setOf(0, 3), entry.excludedNextUpSeasons)
        assertEquals("local", entry.source)
        val saved = Json.parseToJsonElement(WatchProgressCodec.encodeEntries(listOf(entry)))
        val row = saved.jsonObject.getValue("entries").jsonArray.single().jsonObject
        assertEquals("server-key", row.getValue("progressKey").jsonPrimitive.content)
        assertEquals("4200", row.getValue("lastPositionMs").jsonPrimitive.content)
    }

    @Test
    fun readsLegacyWatchedRowsAndLibraryItems() {
        val history = """{"items":[{"id":"tt1","type":"movie","name":"Title","markedAtEpochMs":8}]}"""
        val watched = Json.decodeFromString<StoredWatchedPayload>(history)
        assertEquals(8L, watched.items.single().markedAtEpochMs)
        val library = """{"items":[{"id":"tt1","type":"movie","name":"Title","savedAtEpochMs":12,
            "posterShape":"Landscape","listRanks":{"a":5}}]}"""
        val item = LibraryStoragePayloadCodec.decode(library).items.single()
        assertEquals(PosterShape.Landscape, item.posterShape)
        assertEquals(mapOf("a" to 5), item.listRanks)
    }

    @Test
    fun simklStatusKeepsItsServiceSpelling() {
        val item = Json.decodeFromString<StoredSimklLibraryEntry>("""{"status":"plantowatch"}""").toDomain()
        assertEquals(SimklListStatus.PLAN_TO_WATCH, item.status)
        assertEquals("""{"status":"plantowatch"}""", Json.encodeToString(item.toWire()))
    }
}

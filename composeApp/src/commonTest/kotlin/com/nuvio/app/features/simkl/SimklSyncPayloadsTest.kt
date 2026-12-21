package com.nuvio.app.features.simkl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

class SimklSyncPayloadsTest {
    @Test
    fun legacySnapshotKeepsNumericAndTextIdsDistinctWithoutDroppingPlaybackOrWatermarks() {
        val payload = """
            {
              "schemaVersion":1,
              "isInitialized":true,
              "watermark":"t1",
              "entries":[{"mediaType":"anime","status":"plantowatch",
                "show":{"ids":{"simkl":21,"tvdb":"00045","imdb":"tt1"}}}],
              "activities":{"tv_shows":{"removed_from_list":"t0"}},
              "playback":[{"id":3,"paused_at":"t2","episode":{"tvdb_number":5}}]
            }
        """.trimIndent()
        val json = Json { encodeDefaults = true; explicitNulls = false }
        val snapshot = json.decodeFromString<StoredSimklSyncSnapshot>(payload).toDomain()
        val entry = snapshot.entries.single()
        assertEquals(SimklMediaType.ANIME, entry.mediaType)
        assertEquals(SimklListStatus.PLAN_TO_WATCH, entry.status)
        assertEquals("anime:simkl:21", entry.stableKey())
        assertEquals("t0", snapshot.activities?.tvShows?.removedFromList)
        assertEquals(5, snapshot.playback.single().episode?.tvdbNumber)
        val media = requireNotNull(entry.show)
        assertEquals(SimklId("00045"), media.ids["tvdb"])
        assertFalse(media.ids.getValue("simkl").isText)
        assertTrue(media.ids.getValue("imdb").isText)
        val encoded = json.encodeToString(snapshot.toWire())
        val restored = json.decodeFromString<StoredSimklSyncSnapshot>(encoded)
        assertEquals(JsonPrimitive(21), restored.entries.single().show?.ids?.get("simkl"))
        assertEquals(JsonPrimitive("00045"), restored.entries.single().show?.ids?.get("tvdb"))
        assertEquals(snapshot, restored.toDomain())
    }

    @Test
    fun projectedIdsKeepLeadingZeroes() {
        val media = SimklMedia(ids = mapOf("tvdb" to JsonPrimitive("00045")))
        assertEquals("tvdb:00045", media.canonicalContentId(SimklAnimeIdPreference.TVDB))
    }
}

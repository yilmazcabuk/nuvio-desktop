package com.nuvio.app.features.calendar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredCalendarTest {
    @Test
    fun legacySnapshotAndPushKeepTheirFieldNames() {
        val payload = """{
            "series":[{"content_id":"show","content_type":"series","fetched_at":23,"next_refresh_at":24,
            "episodes":[{"video_id":"ep","season":1,"episode":2,"released":"2026-03-03"}]}],
            "pending":["show"],"retries":{"other":{"failures":1,"retry_at":123}}}"""
        val stored = Json.decodeFromString(StoredCalendarSnapshot.serializer(), payload)
        val snapshot = stored.snapshot()
        assertEquals(stored, snapshot.stored())
        assertEquals(123L, snapshot.retries["other"]?.retryAt)
        val pushed = encodeCalendarPush(snapshot.series).jsonArray.single().jsonObject
        assertEquals("ep", pushed.getValue("episodes").jsonArray.single().jsonObject.getValue("video_id").jsonPrimitive.content)
        assertEquals("24", pushed.getValue("next_refresh_at").jsonPrimitive.content)
    }
}

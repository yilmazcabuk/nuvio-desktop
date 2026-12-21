package com.nuvio.app.features.downloads

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadStorageCompatibilityTest {
    @Test
    fun storedDownloadRetainsItsStatusNameAndOptionalFields() {
        val stored = """
            {
                "id":"a", "contentType":"movie", "parentMetaId":"tt1", "parentMetaType":"movie",
                "videoId":"v", "title":"Film", "streamTitle":"Film HD", "providerName":"provider",
                "sourceUrl":"https://example.org/video.mp4", "fileName":"film.mp4",
                "status":"Paused", "createdAtEpochMs":1, "updatedAtEpochMs":2, "downloadedBytes":32
            }
        """.trimIndent()
        val item = Json.decodeFromString<DownloadItem>(stored)
        assertEquals(DownloadStatus.Paused, item.status)
        val resumed = item.withTransfer(item.transfer.resumed(3))
        val updated = Json.parseToJsonElement(stored.replace("Paused", "Downloading").replace("Ms\":2", "Ms\":3"))
        assertEquals(updated, Json.parseToJsonElement(Json.encodeToString(resumed)))
    }
}

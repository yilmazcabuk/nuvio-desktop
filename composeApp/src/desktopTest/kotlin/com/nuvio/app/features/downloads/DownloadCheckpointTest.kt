package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.features.profiles.ProfileRepository
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadCheckpointTest {
    @Test
    fun completedFileIsResolvedOnUseAndOnlyItsOwningProfileIsUpdated() {
        val owner = ProfileRepository.activeProfileId
        val other = owner + 1
        val original = DownloadsStorage.loadPayload(owner)
        val otherOriginal = DownloadsStorage.loadPayload(other)
        val directory = Files.createDirectories(DesktopStorage.rootDir.resolve("downloads"))
        val media = Files.createTempFile(directory, "checkpoint", ".mp4").toFile()
        val payload = """
            {"items":[{
                "id":"one","contentType":"movie","parentMetaId":"tt1","parentMetaType":"movie",
                "videoId":"tt1","title":"Film","streamTitle":"Film HD","providerName":"local",
                "sourceUrl":"https://example.org/movie","fileName":"${media.name}",
                "status":"Completed","createdAtEpochMs":1,"updatedAtEpochMs":2
            }]}
        """.trimIndent()
        try {
            DownloadsRepository.clearLocalState()
            DownloadsStorage.savePayload(owner, payload)
            DownloadsStorage.savePayload(other, """{"items":[]}""")
            DownloadsRepository.ensureLoaded()
            val item = DownloadsRepository.uiState.value.items.single()
            assertNull(item.localFileUri)
            assertTrue(DownloadsRepository.isPlayableDownload(item))
            assertEquals(payload, DownloadsStorage.loadPayload(owner))
            val uri = media.toURI().toString()
            assertEquals(uri, DownloadsRepository.playableLocalFileUri(item))
            DownloadsRepository.clearLocalState()
            DownloadsRepository.ensureLoaded()
            assertEquals(uri, DownloadsRepository.uiState.value.items.single().localFileUri)
            assertEquals("""{"items":[]}""", DownloadsStorage.loadPayload(other))
        } finally {
            DownloadsRepository.clearLocalState()
            DesktopStorage.store("nuvio_downloads").apply {
                putString(ProfileScopedKey.of("downloads", owner), original)
                putString(ProfileScopedKey.of("downloads", other), otherOriginal)
            }
            Files.deleteIfExists(media.toPath())
        }
    }
}

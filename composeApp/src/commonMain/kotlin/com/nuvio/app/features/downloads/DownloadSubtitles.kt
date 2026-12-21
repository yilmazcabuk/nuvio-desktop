@file:kotlinx.serialization.UseSerializers(com.nuvio.app.features.downloads.DownloadedSubtitleSerializer::class)

package com.nuvio.app.features.downloads

import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.player.PlayerSubtitleCueParser
import com.nuvio.app.features.player.loadAddonSubtitles
import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object DownloadSubtitles {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun prepare(item: DownloadItem, localVideoUri: String): Unit = withContext(Dispatchers.Default) {
        val storage = DownloadSubtitleStorage(localVideoUri)
        val manifest = readManifest(storage)
        downloadOfflineSubtitles(
            sourceSubtitles = item.sourceSubtitles,
            tracks = manifest.tracks,
            complete = manifest.complete,
            exists = { storage.localFileUri(it) != null },
            loadAddons = {
                loadAddonSubtitles(item.subtitleRequests).map {
                    StreamSubtitle(url = it.url, language = it.language, name = it.display)
                }
            },
            fetch = { httpGetTextWithHeaders(it.url, it.headers.orEmpty()) },
            isValid = { body, url -> PlayerSubtitleCueParser.parse(body, url).isNotEmpty() },
            fileExtension = { body, url -> PlayerSubtitleCueParser.fileExtension(body, url) },
            save = storage::write,
            saveManifest = { tracks, complete ->
                storage.write("manifest.json", json.encodeToString(SubtitleManifest(complete, tracks)))
            },
        )
    }

    fun localSubtitles(localVideoUri: String): List<StreamSubtitle> {
        if (!localVideoUri.startsWith("file:")) return emptyList()
        val storage = DownloadSubtitleStorage(localVideoUri)
        return readManifest(storage).tracks.mapNotNull { track ->
            val uri = storage.localFileUri(track.fileName) ?: return@mapNotNull null
            StreamSubtitle(url = uri, language = track.language, name = track.name)
        }
    }

    private fun readManifest(storage: DownloadSubtitleStorage): SubtitleManifest =
        runCatching {
            storage.read("manifest.json")?.let { json.decodeFromString<SubtitleManifest>(it) }
        }.getOrNull() ?: SubtitleManifest()
}

@Serializable
private data class SubtitleManifest(
    val complete: Boolean = false,
    val tracks: List<DownloadedSubtitle> = emptyList(),
)

internal expect class DownloadSubtitleStorage(localVideoUri: String) {
    fun read(fileName: String): String?
    fun write(fileName: String, text: String)
    fun localFileUri(fileName: String): String?
    fun remove()
}

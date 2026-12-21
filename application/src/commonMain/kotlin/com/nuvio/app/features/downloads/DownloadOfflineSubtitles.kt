package com.nuvio.app.features.downloads

import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Resume from the last written manifest. One unusable track must not fail a video download. */
suspend fun downloadOfflineSubtitles(
    sourceSubtitles: List<StreamSubtitle>,
    tracks: List<DownloadedSubtitle>,
    complete: Boolean,
    exists: (String) -> Boolean,
    loadAddons: suspend () -> List<StreamSubtitle>,
    fetch: suspend (StreamSubtitle) -> String?,
    isValid: (body: String, url: String) -> Boolean,
    fileExtension: (body: String, url: String) -> String,
    save: (fileName: String, body: String) -> Unit,
    saveManifest: (tracks: List<DownloadedSubtitle>, complete: Boolean) -> Unit,
) {
    val saved = tracks.filter { exists(it.fileName) }.toMutableList()
    if (complete && saved.size == tracks.size) return
    var nextFileIndex = (saved.maxOfOrNull { it.fileName.substringBefore('.').toIntOrNull() ?: -1 } ?: -1) + 1
    val pending = (sourceSubtitles + loadAddons())
        .distinctBy { it.url }
        .filter { subtitle ->
            (subtitle.url.startsWith("https://", true) || subtitle.url.startsWith("http://", true)) &&
                saved.none { it.sourceUrl == subtitle.url }
        }
    for (batch in pending.chunked(4)) {
        val fetched = coroutineScope {
            batch.map { subtitle ->
                async {
                    val body = try {
                        withTimeoutOrNull(15_000L) {
                            fetch(subtitle)
                        }?.takeIf { it.isNotBlank() && isValid(it, subtitle.url) }
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        null
                    }
                    subtitle to body
                }
            }.awaitAll()
        }
        for ((subtitle, body) in fetched) {
            currentCoroutineContext().ensureActive()
            if (body == null) continue
            val extension = fileExtension(body, subtitle.url)
            val fileName = "${nextFileIndex++}.$extension"
            try {
                save(fileName, body)
                saved += DownloadedSubtitle(subtitle.url, fileName, subtitle.language, subtitle.name)
                saveManifest(saved.toList(), false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
            }
        }
    }
    currentCoroutineContext().ensureActive()
    try {
        saveManifest(saved.toList(), true)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
    }
}

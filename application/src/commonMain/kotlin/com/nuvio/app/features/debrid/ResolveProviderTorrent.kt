package com.nuvio.app.features.debrid

import kotlinx.coroutines.CancellationException

data class TorrentCreation<Id : Any>(val id: Id?, val failure: DirectDebridResolveResult)

/** Providers which create a temporary torrent remove it on every incomplete resolution. */
suspend fun <Id : Any> resolveProviderTorrent(
    create: suspend () -> TorrentCreation<Id>,
    selectFile: suspend (Id) -> DebridTorrentFile?,
    download: suspend (Id, Int) -> DebridDownload?,
    discard: suspend (Id) -> Unit = {},
    fallbackName: String? = null,
    fallbackSize: Long? = null,
): DirectDebridResolveResult {
    return try {
        val created = create()
        val id = created.id ?: return created.failure
        var resolved = false
        try {
            val file = selectFile(id) ?: return DirectDebridResolveResult.Stale
            val link = download(id, file.id) ?: return DirectDebridResolveResult.Stale
            val result = link.toResolvedLink(file, fallbackName, fallbackSize)
            resolved = result is DirectDebridResolveResult.Success
            result
        } finally {
            if (!resolved) runCatching { discard(id) }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        DirectDebridResolveResult.Error
    }
}

/** Real-Debrid exposes links only after the requested file is selected. */
suspend fun requestSelectedDownload(
    select: suspend () -> Boolean,
    link: suspend () -> String?,
    unrestrict: suspend (String) -> DebridDownload?,
): DebridDownload? {
    if (!select()) return null
    return unrestrict(link() ?: return null)
}

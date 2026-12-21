package com.nuvio.app.features.debrid

data class DebridTorrentFile(val id: Int, val name: String?, val size: Long?)

data class DebridDownload(val url: String?, val name: String? = null, val size: Long? = null)

fun DebridDownload.toResolvedLink(
    file: DebridTorrentFile,
    fallbackName: String?,
    fallbackSize: Long?,
): DirectDebridResolveResult {
    val link = url?.takeIf { it.isNotBlank() } ?: return DirectDebridResolveResult.Stale
    return DirectDebridResolveResult.Success(
        link,
        name?.takeIf { it.isNotBlank() } ?: file.name?.takeIf { it.isNotBlank() } ?: fallbackName,
        size ?: file.size ?: fallbackSize,
    )
}

fun directDownloadRejection(message: String?, code: String?): DirectDebridResolveResult {
    val details = listOfNotNull(message, code).joinToString(" ").lowercase()
    return if ("cache" in details || "not found" in details) DirectDebridResolveResult.NotCached
        else DirectDebridResolveResult.Stale
}

fun downloadedLink(status: String?, links: List<String>?): String? =
    if (status.equals("downloaded", ignoreCase = true)) links.orEmpty().firstOrNull { it.isNotBlank() } else null

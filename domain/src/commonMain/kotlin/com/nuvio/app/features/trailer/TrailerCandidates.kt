package com.nuvio.app.features.trailer

fun preferTrailerManifest(manifestHeight: Int?, progressiveHeight: Int?): Boolean =
    manifestHeight != null && (progressiveHeight == null || manifestHeight > progressiveHeight)

fun trailerServers(value: String?): List<String> =
    value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

fun trailerProbeUrls(
    url: String,
    host: String,
    servers: List<String>,
    replaceHost: (String) -> String = { url.replace(host, it) },
): List<String> = buildList {
    add(url)
    servers.forEachIndexed { index, server ->
        val alternate = host
            .replaceFirst(Regex("^rr\\d+---"), "rr${index + 1}---")
            .replaceFirst(Regex("sn-[a-z0-9]+-[a-z0-9]+"), server)
        if (alternate != host) add(replaceHost(alternate))
    }
}

data class ManifestCandidate(
    val client: String,
    val priority: Int,
    val manifestUrl: String,
    val selectedVariantUrl: String,
    val height: Int,
    val bandwidth: Long,
)

data class TrailerCandidates(
    val manifest: ManifestCandidate?,
    val progressive: StreamCandidate?,
    val video: StreamCandidate?,
    val audio: StreamCandidate?,
) {
    val combinedIsManifest: Boolean get() = preferTrailerManifest(manifest?.height, progressive?.height)

    fun combinedUrl(useVariant: Boolean = false): String? = when {
        !combinedIsManifest -> progressive?.url
        useVariant -> manifest?.selectedVariantUrl
        else -> manifest?.manifestUrl
    }

    fun preferManifestPlayback(alwaysPreferSeparate: Boolean): Boolean =
        manifest != null && (video == null || (!alwaysPreferSeparate && manifest.height >= video.height))
}

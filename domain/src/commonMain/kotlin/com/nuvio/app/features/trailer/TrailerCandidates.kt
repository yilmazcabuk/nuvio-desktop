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

package com.nuvio.app.features.plugins

import kotlinx.coroutines.CancellationException

class LoadedScraper<T : ScraperDefinition>(
    val definition: T,
    val id: String,
    val enabled: Boolean,
    val code: String,
)

/** A missing scraper must not prevent the remaining supported entries from being installed. */
suspend fun <T : ScraperDefinition> loadPluginScrapers(
    manifestUrl: String,
    definitions: List<T>,
    platformTags: Set<String>,
    previous: Map<String, PluginScraper>,
    fetch: suspend (url: String) -> String,
    cache: (id: String, code: String) -> Unit,
): List<LoadedScraper<T>> {
    val baseUrl = manifestUrl.substringBefore("?").removeSuffix("/manifest.json")
    return definitions.filter { it.supportsPlatform(platformTags) }.mapNotNull { info ->
        val filename = info.filename
        val url = if (filename.startsWith("http://") || filename.startsWith("https://")) {
            filename
        } else {
            "$baseUrl/${filename.trimStart('/')}"
        }
        try {
            val code = fetch(url)
            val id = "${manifestUrl.lowercase()}:${info.id}"
            cache(id, code)
            val enabled = info.enabled && (previous[id]?.enabled ?: true)
            LoadedScraper(info, id, enabled, code)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

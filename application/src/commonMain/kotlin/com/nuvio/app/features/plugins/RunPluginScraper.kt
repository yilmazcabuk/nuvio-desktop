package com.nuvio.app.features.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow

class RunPluginScraper(
    private val state: StateFlow<PluginsUiState>,
    private val missing: suspend () -> String,
    private val resolveId: suspend (String, String) -> String?,
    private val run: suspend (PluginScraper, String, String, Int?, Int?, Boolean) -> List<PluginRuntimeResult>,
) {
    suspend fun test(scraperId: String): Result<List<PluginRuntimeResult>> {
        val scraper = state.value.scrapers.find { it.id == scraperId }
            ?: return Result.failure(IllegalArgumentException(missing()))
        val movie = scraper.supportsType("movie")
        return execute(scraper, "603", if (movie) "movie" else "tv", if (movie) null else 1, if (movie) null else 1, false)
    }

    suspend fun execute(
        scraper: PluginScraper,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
        respectSearchPause: Boolean = true,
    ): Result<List<PluginRuntimeResult>> {
        if (state.value.repositories.none { it.manifestUrl == scraper.repositoryUrl && it.enabled }) {
            return Result.failure(IllegalStateException(missing()))
        }
        val trimmed = tmdbId.trim()
        val resolved = if (trimmed.isBlank()) tmdbId else resolveId(trimmed, mediaType) ?: trimmed
        val type = jsPluginMediaType(normalizePluginType(mediaType), scraper.supportedTypes, season, episode)
        return try {
            Result.success(run(scraper, resolved, type, season, episode, respectSearchPause))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }
}

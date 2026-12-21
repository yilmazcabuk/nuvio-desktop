package com.nuvio.app.features.mdblist

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.buildTmdbUrl
import com.nuvio.app.features.tracking.parseTrackingExternalIds
import com.nuvio.app.features.trakt.EpisodeMappingEntry
import com.nuvio.app.features.trakt.TraktEpisodeMappingService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val mappingLog = Logger.withTag("MdbListEpMap")

internal fun createMdbListEpisodeMappings(scope: CoroutineScope) = MdbListEpisodeMappingService(
    coroutineScope = scope,
    addonEpisodes = { contentId -> TraktEpisodeMappingService.getAddonEpisodes(contentId, "series") },
    tmdb = TmdbMdbListEpisodes,
    warning = { message -> mappingLog.w { message } },
    debug = { message -> mappingLog.d { message } },
)

internal object TmdbMdbListEpisodes : MdbListTmdbEpisodes {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun showId(contentId: String): Long? {
        val ids = parseTrackingExternalIds(contentId)
        ids.tmdb?.takeIf { it > 0 }?.let { return it }
        ids.imdb?.let { return TmdbService.ensureTmdbId(it, "tv")?.toLongOrNull() }
        ids.tvdb?.let { tvdb ->
            return fetch<TmdbFindDto>("find/$tvdb", mapOf("external_source" to "tvdb_id"))
                ?.tvResults?.firstOrNull()?.id
        }
        return null
    }

    override suspend fun seasonCounts(showId: Long): Map<Int, Int> =
        fetch<TmdbShowDto>("tv/$showId", mapOf("language" to LANGUAGE))?.seasons.orEmpty()
            .mapNotNull { season ->
                val number = season.seasonNumber?.takeIf { it > 0 } ?: return@mapNotNull null
                val count = season.episodeCount?.takeIf { it > 0 } ?: return@mapNotNull null
                number to count
            }
            .toMap()

    override suspend fun episodes(showId: Long, season: Int): List<EpisodeMappingEntry> =
        fetch<TmdbSeasonDto>("tv/$showId/season/$season", mapOf("language" to LANGUAGE))?.episodes.orEmpty()
            .mapNotNull { episode ->
                val number = episode.episodeNumber?.takeIf { it > 0 } ?: return@mapNotNull null
                EpisodeMappingEntry(season = season, episode = number, title = episode.name)
            }

    private suspend inline fun <reified T> fetch(endpoint: String, query: Map<String, String>): T? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey().takeIf(String::isNotBlank) ?: return null
        return try {
            json.decodeFromString<T>(httpGetText(buildTmdbUrl(endpoint = endpoint, apiKey = apiKey, query = query)))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private const val LANGUAGE = "en-US"
}

@Serializable
private data class TmdbFindDto(@SerialName("tv_results") val tvResults: List<TmdbIdDto> = emptyList())

@Serializable
private data class TmdbIdDto(val id: Long)

@Serializable
private data class TmdbShowDto(val seasons: List<TmdbSeasonSummaryDto> = emptyList())

@Serializable
private data class TmdbSeasonSummaryDto(
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
)

@Serializable
private data class TmdbSeasonDto(val episodes: List<TmdbEpisodeDto> = emptyList())

@Serializable
private data class TmdbEpisodeDto(
    val name: String? = null,
    @SerialName("episode_number") val episodeNumber: Int? = null,
)

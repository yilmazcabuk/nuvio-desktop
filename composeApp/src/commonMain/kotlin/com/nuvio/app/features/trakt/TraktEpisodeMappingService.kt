package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.details.MetaDetailsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

private const val BASE_URL = "https://api.trakt.tv"

private val log = Logger.withTag("TraktEpMapSvc")
private val json = Json { ignoreUnknownKeys = true }

val TraktEpisodeMappingService: MapTraktEpisodes = MapTraktEpisodes(
    fetchVideos = { type, id -> MetaDetailsRepository.fetch(type = type, id = id)?.videos },
    fetchSeasons = ::fetchSeasons,
    clock = TimeSource.Monotonic,
    report = { stats -> log.i { stats } },
)

private suspend fun fetchSeasons(showLookupId: String): List<EpisodeMappingEntry>? {
    val headers = TraktAuthRepository.authorizedHeaders() ?: return null
    // Trakt API: GET /shows/{id}/seasons?extended=episodes
    val url = "$BASE_URL/shows/$showLookupId/seasons?extended=episodes"
    val payload = runCatching {
        httpGetTextWithHeaders(url = url, headers = headers)
    }.onFailure { e ->
        if (e is CancellationException) throw e
        log.w { "getTraktEpisodes: seasons request failed id=$showLookupId: ${e.message}" }
    }.getOrNull() ?: return null
    return parseTraktSeasonsPayload(payload)
}

private fun parseTraktSeasonsPayload(payload: String): List<EpisodeMappingEntry> {
    val seasons = runCatching {
        json.decodeFromString<List<TraktSeasonDto>>(payload)
    }.getOrNull() ?: return emptyList()

    return seasons
        .asSequence()
        .filter { (it.number ?: 0) > 0 } // Skip specials (season 0)
        .sortedBy { it.number }
        .flatMap { seasonDto ->
            seasonDto.episodes.orEmpty().asSequence().mapNotNull { episodeDto ->
                val seasonNumber = episodeDto.season ?: seasonDto.number ?: return@mapNotNull null
                val episodeNumber = episodeDto.number ?: return@mapNotNull null
                EpisodeMappingEntry(
                    season = seasonNumber,
                    episode = episodeNumber,
                    title = episodeDto.title,
                )
            }
        }
        .toList()
}

@Serializable
private data class TraktSeasonDto(
    @SerialName("number") val number: Int? = null,
    @SerialName("episodes") val episodes: List<TraktSeasonEpisodeDto>? = null,
)

@Serializable
private data class TraktSeasonEpisodeDto(
    @SerialName("number") val number: Int? = null,
    @SerialName("season") val season: Int? = null,
    @SerialName("title") val title: String? = null,
)

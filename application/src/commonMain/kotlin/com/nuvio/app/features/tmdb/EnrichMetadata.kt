package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaDetails
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class EnrichMetadata(
    private val ensureTmdbId: suspend (id: String, type: String, imdbId: String?) -> String?,
    private val fetchEnrichment: suspend (String, String, String, TmdbSettings) -> TmdbEnrichment?,
    private val fetchEpisodeEnrichment: suspend (String, List<Int>, String) -> Map<Pair<Int, Int>, TmdbEpisodeEnrichment>,
    private val prefersTmdb: () -> Boolean,
) {
    suspend fun enrichMeta(
        meta: MetaDetails,
        fallbackItemId: String,
        settings: TmdbSettings,
    ): MetaDetails {
        if (!settings.enabled) return meta

        val tmdbType = normalizeMetaType(meta.type)
        val tmdbId = ensureTmdbId(meta.id, tmdbType, meta.imdbId)
            ?: ensureTmdbId(fallbackItemId, tmdbType, meta.imdbId)
            ?: return meta

        val needsEpisodes = (
            settings.useEpisodes || settings.useSeasonPosters
        ) && tmdbType == "tv"
        val (enrichment, episodeMap) = coroutineScope {
            val enrichmentDeferred = async {
                fetchEnrichment(
                    tmdbId,
                    tmdbType,
                    settings.language,
                    settings,
                )
            }
            val episodeDeferred = if (needsEpisodes) {
                async {
                    val seasons = meta.videos.mapNotNull { it.season }.distinct()
                    fetchEpisodeEnrichment(
                        tmdbId,
                        seasons,
                        settings.language,
                    )
                }
            } else {
                null
            }
            enrichmentDeferred.await() to episodeDeferred?.await()
        }

        return applyTmdbEnrichment(
            meta = meta,
            enrichment = enrichment,
            episodeMap = episodeMap.orEmpty(),
            settings = settings,
            tmdbIsPreferredSource = enrichment != null && settings.useMoreLikeThis && prefersTmdb(),
        )
    }

    suspend fun fetchStandaloneMeta(
        type: String,
        id: String,
        settings: TmdbSettings,
    ): MetaDetails? {
        val tmdbId = id
            .takeIf { it.startsWith("tmdb:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.substringBefore(':')
            ?.toIntOrNull()
            ?: return null
        val tmdbType = normalizeMetaType(type)
        val enrichment = fetchEnrichment(
            tmdbId.toString(),
            tmdbType,
            settings.language,
            settings,
        ) ?: return null

        return buildStandaloneMeta(
            type = type,
            id = id,
            tmdbId = tmdbId,
            enrichment = enrichment,
        )
    }
}

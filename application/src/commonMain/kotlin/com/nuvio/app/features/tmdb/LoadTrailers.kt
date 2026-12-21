package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaTrailer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Fetch title-level trailers first and retain season order even if responses arrive out of order. */
suspend fun loadTrailers(
    language: String,
    trailerLabel: String,
    seasonCount: suspend () -> Int,
    fetch: suspend (season: Int?) -> List<MetaTrailer>,
): List<MetaTrailer> = coroutineScope {
    val primary = fetch(null)
    val seasons = (1..seasonCount()).map { season ->
        async { fetch(season) }
    }.awaitAll()
    orderedTrailers(primary + seasons.flatten(), language, trailerLabel)
}

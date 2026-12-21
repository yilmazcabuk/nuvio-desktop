package com.nuvio.app.features.usenet

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.streams.StreamItem

private val IMDB_ID = Regex("tt\\d+")

/**
 * [videoId] on IMDb when the title it belongs to has an IMDb id of its own ([contentId]): an
 * episode then keeps the title's numbering ([season], [episode]), as on any IMDb title, unless its
 * [video] gives its IMDb numbering. Null when [contentId] is not an IMDb id or an episode has no
 * numbering.
 */
internal fun contentImdbEquivalent(contentId: String?, video: MetaVideo?, series: Boolean,
    season: Int?, episode: Int?): ImdbEquivalent? {
    val imdb = contentId?.trim()?.takeIf { IMDB_ID.matches(it) } ?: return null
    if (!series) return ImdbEquivalent(imdb, null, null)
    val imdbSeason = video?.imdbSeason?.takeIf { it >= 0 }
    val imdbEpisode = video?.imdbEpisode?.takeIf { it >= 1 }
    if (imdbSeason != null && imdbEpisode != null) return ImdbEquivalent(imdb, imdbSeason, imdbEpisode)
    val ownSeason = season?.takeIf { it >= 0 } ?: return null
    val ownEpisode = episode?.takeIf { it >= 1 } ?: return null
    return ImdbEquivalent(imdb, ownSeason, ownEpisode)
}

/**
 * [videoId] on IMDb, as its anime catalog's [meta] gives it. An episode needs its IMDb season and
 * episode too: the catalog's own numbers restart with each season's entry or run past a thousand,
 * and would name another episode. Null when the meta does not say.
 */
internal fun imdbEquivalent(meta: MetaDetails, videoId: String, series: Boolean): ImdbEquivalent? {
    if (!series) return meta.imdbId?.trim()?.takeIf { IMDB_ID.matches(it) }?.let { ImdbEquivalent(it, null, null) }
    val video = meta.videos.firstOrNull { it.id == videoId.trim() } ?: return null
    val imdb = (video.imdbId ?: meta.imdbId?.trim())?.takeIf { IMDB_ID.matches(it) } ?: return null
    val season = video.imdbSeason?.takeIf { it >= 0 } ?: return null
    val episode = video.imdbEpisode?.takeIf { it >= 1 } ?: return null
    return ImdbEquivalent(imdb, season, episode)
}

/**
 * The season and episode the engine picks a pack's file by: those the release was searched by
 * when they differ from the episode's own, the episode's otherwise.
 */
internal fun engineEpisode(stream: StreamItem, season: Int?, episode: Int?): Pair<Int?, Int?> {
    val searchedSeason = stream.usenetSeason
    val searchedEpisode = stream.usenetEpisode
    return if (searchedSeason != null && searchedEpisode != null) searchedSeason to searchedEpisode else season to episode
}

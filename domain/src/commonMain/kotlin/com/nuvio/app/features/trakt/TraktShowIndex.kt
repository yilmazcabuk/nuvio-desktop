package com.nuvio.app.features.trakt

import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.buildPlaybackVideoId

private const val AMBIGUOUS_ID_MARKER = "__ambiguous__"

data class TraktProgressMedia(val ids: TraktIdentifierSet?, val title: String?)

data class TraktProgressEpisode(
    val season: Int?,
    val number: Int?,
    val title: String?,
    val fallbackVideoId: String?,
)

data class TraktPlayback(
    val id: Long?,
    val progress: Float?,
    val pausedAt: String?,
    val movie: TraktProgressMedia?,
    val show: TraktProgressMedia?,
    val episode: TraktProgressEpisode?,
)

data class TraktWatchedShow(
    val show: TraktProgressMedia?,
    val lastWatchedAt: String?,
    val seasons: List<TraktWatchedSeason>,
)

data class TraktWatchedSeason(val number: Int?, val episodes: List<TraktWatchedEpisode>)

data class TraktWatchedEpisode(val number: Int?, val plays: Int?, val lastWatchedAt: String?)

data class TraktShowIndex(
    val episodesById: Map<String, Set<Pair<Int, Int>>> = emptyMap(),
    val paths: Map<String, String> = emptyMap(),
    val siblings: Map<String, Set<String>> = emptyMap(),
)

fun buildTraktShowIndex(items: List<TraktWatchedShow>): TraktShowIndex {
    val siblingsMap = mutableMapOf<String, MutableSet<String>>()

    items.forEach { item ->
        val keys = watchedShowLookupKeys(item.show?.ids)
        if (keys.size <= 1) return@forEach
        for (key in keys) {
            val existing = siblingsMap[key]
            if (existing != null) {
                existing.clear()
                existing.add(AMBIGUOUS_ID_MARKER)
            } else {
                siblingsMap[key] = (keys - key).toMutableSet()
            }
        }
    }

    val ambiguousIds = siblingsMap.entries
        .filter { (_, siblings) -> AMBIGUOUS_ID_MARKER in siblings }
        .mapTo(mutableSetOf()) { (key, _) -> key }

    val episodesByKey = mutableMapOf<String, MutableSet<Pair<Int, Int>>>()
    val pathIdsByKey = mutableMapOf<String, String>()

    items.forEach { item ->
        val ids = item.show?.ids ?: return@forEach
        val keys = watchedShowLookupKeys(ids).filter { it !in ambiguousIds }
        if (keys.isEmpty()) return@forEach

        val traktPathId = ids.slug?.takeIf { it.isNotBlank() } ?: ids.trakt?.toString()
        if (traktPathId != null) {
            keys.forEach { key -> pathIdsByKey[key] = traktPathId }
        }

        val episodes = mutableSetOf<Pair<Int, Int>>()
        item.seasons
            .filter { (it.number ?: 0) > 0 }
            .forEach { season ->
                val seasonNumber = season.number ?: return@forEach
                season.episodes
                    .filter { episode -> (episode.number ?: 0) > 0 && (episode.plays ?: 1) > 0 }
                    .forEach { episode ->
                        val episodeNumber = episode.number ?: return@forEach
                        episodes.add(seasonNumber to episodeNumber)
                    }
            }

        if (episodes.isNotEmpty()) {
            keys.forEach { key ->
                episodesByKey.getOrPut(key) { mutableSetOf() }.addAll(episodes)
            }
        }
    }

    return TraktShowIndex(
        episodesById = episodesByKey.mapValues { (_, episodes) -> episodes.toSet() },
        paths = pathIdsByKey,
        siblings = siblingsMap.mapValues { (_, siblings) -> siblings.toSet() },
    )
}

fun TraktShowIndex.fixAmbiguousWatchedShowSeeds(
    seeds: List<WatchProgressEntry>,
): List<WatchProgressEntry> {
    val ambiguousIds = siblings.entries
        .filter { (_, siblings) -> AMBIGUOUS_ID_MARKER in siblings }
        .mapTo(mutableSetOf()) { (key, _) -> key }
    if (ambiguousIds.isEmpty()) return seeds

    return seeds.map { seed ->
        if (!seed.parentMetaId.startsWith("tt") || seed.parentMetaId !in ambiguousIds) {
            seed
        } else {
            val tmdbSibling = siblings[seed.parentMetaId]
                ?.firstOrNull { it.startsWith("tmdb:") }
            if (tmdbSibling == null) {
                seed
            } else {
                val remappedVideoId = if (seed.seasonNumber != null && seed.episodeNumber != null) {
                    buildPlaybackVideoId(
                        parentMetaId = tmdbSibling,
                        seasonNumber = seed.seasonNumber,
                        episodeNumber = seed.episodeNumber,
                        fallbackVideoId = null,
                    )
                } else {
                    tmdbSibling
                }
                seed.copy(parentMetaId = tmdbSibling, videoId = remappedVideoId)
            }
        }
    }
}

private fun watchedShowLookupKeys(ids: TraktIdentifierSet?): List<String> {
    if (ids == null) return emptyList()
    return buildList {
        ids.imdb?.takeIf { it.isNotBlank() }?.let { add(it) }
        ids.tmdb?.let { add("tmdb:$it") }
        ids.trakt?.let { add("trakt:$it") }
        ids.slug?.takeIf { it.isNotBlank() }?.let { add(it) }
    }
}

fun canonicalTraktLookupKey(contentId: String): String {
    val canonical = normalizeTraktContentId(
        ids = parseTraktIds(contentId),
        fallback = contentId.trim(),
    )
    return canonical.takeIf { it.isNotBlank() } ?: contentId.trim()
}

fun TraktShowIndex.withWatchedEpisode(
    contentId: String,
    season: Int,
    episode: Int,
    add: Boolean,
): TraktShowIndex {
    val key = contentId.trim()
    if (key.isBlank()) return this
    val keysToUpdate = siblings[key]
        ?.let { siblings -> (siblings + key).filter { it != AMBIGUOUS_ID_MARKER && !it.startsWith("trakt:") } }
        ?: listOf(key)
    val updated = episodesById.toMutableMap()
    var changed = false
    keysToUpdate.forEach { lookupKey ->
        val current = updated[lookupKey].orEmpty()
        val pair = season to episode
        val next = if (add) current + pair else current - pair
        if (next != current) {
            updated[lookupKey] = next
            changed = true
        }
    }
    return if (changed) copy(episodesById = updated) else this
}

fun TraktShowIndex.isHidden(contentId: String, ids: Set<String>): Boolean {
    if (ids.isEmpty()) return false
    val parsed = parseTraktIds(contentId)
    val keys = buildList {
        add(contentId)
        parsed.imdb?.takeIf { it.isNotBlank() }?.let { add(it) }
        parsed.tmdb?.let { add("tmdb:$it") }
        parsed.trakt?.let { add("trakt:$it") }
        siblings[contentId]?.forEach { add(it) }
    }
    return keys.any { ids.contains(it) }
}

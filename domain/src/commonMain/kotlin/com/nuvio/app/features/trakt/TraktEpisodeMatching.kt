package com.nuvio.app.features.trakt

import com.nuvio.app.features.details.MetaVideo

private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
private val COLLAPSED_SPACES = Regex("\\s+")

fun normalizeTraktEpisodeTitle(title: String?): String = title.orEmpty().lowercase()
    .replace(NON_ALPHANUMERIC, " ")
    .trim()
    .replace(COLLAPSED_SPACES, " ")

fun resolveShowLookupId(contentId: String?, videoId: String?): String? {
    fun lookup(id: String?): String? {
        val ids = parseTraktIds(id)
        return ids.imdb?.takeIf { it.isNotBlank() } ?: ids.trakt?.toString() ?: ids.slug?.takeIf { it.isNotBlank() }
    }
    return lookup(contentId) ?: lookup(videoId)
}

fun List<MetaVideo>.toEpisodeMappingEntries(): List<EpisodeMappingEntry> {
    return asSequence()
        .mapNotNull { video ->
            val season = video.season ?: return@mapNotNull null
            val episode = video.episode ?: return@mapNotNull null
            if (season <= 0) return@mapNotNull null
            EpisodeMappingEntry(
                season = season,
                episode = episode,
                title = video.title.takeIf { it.isNotBlank() },
                videoId = video.id.takeIf { it.isNotBlank() },
            )
        }
        .distinctBy { it.videoId ?: "${it.season}:${it.episode}" }
        .sortedWith(compareBy(EpisodeMappingEntry::season, EpisodeMappingEntry::episode))
        .toList()
}

fun sameTraktSeasonStructure(
    addonEpisodes: List<EpisodeMappingEntry>,
    traktEpisodes: List<EpisodeMappingEntry>,
): Boolean {
    val addonPerSeason = addonEpisodes.groupBy { it.season }.mapValues { it.value.size }
    val traktPerSeason = traktEpisodes.groupBy { it.season }.mapValues { it.value.size }
    return addonPerSeason == traktPerSeason
}

inline fun remapEpisodeBetweenLists(
    requestedSeason: Int,
    requestedEpisode: Int,
    requestedVideoId: String?,
    requestedTitle: String?,
    sourceEpisodes: List<EpisodeMappingEntry>,
    targetEpisodes: List<EpisodeMappingEntry>,
    normalizeEpisodeTitle: (String?) -> String = { normalizeTraktEpisodeTitle(it) },
): EpisodeMappingEntry? {
    if (sourceEpisodes.isEmpty() || targetEpisodes.isEmpty()) return null

    val orderedSourceEpisodes = sourceEpisodes
        .sortedWith(compareBy(EpisodeMappingEntry::season, EpisodeMappingEntry::episode))
    val orderedTargetEpisodes = targetEpisodes
        .sortedWith(compareBy(EpisodeMappingEntry::season, EpisodeMappingEntry::episode))

    val currentSourceEpisode = requestedVideoId
        ?.takeIf { it.isNotBlank() }
        ?.let { videoId -> orderedSourceEpisodes.firstOrNull { it.videoId == videoId } }
        ?: orderedSourceEpisodes.firstOrNull {
            it.season == requestedSeason && it.episode == requestedEpisode
        }
        ?: return null

    val normalizedTitle = normalizeEpisodeTitle(requestedTitle ?: currentSourceEpisode.title)
    if (isUsefulEpisodeTitle(normalizedTitle)) {
        val titleMatches = mutableListOf<EpisodeMappingEntry>()
        for (episode in orderedTargetEpisodes) {
            if (normalizeEpisodeTitle(episode.title) == normalizedTitle) {
                titleMatches.add(episode)
            }
        }
        if (titleMatches.size == 1) {
            return titleMatches.first()
        }
    }

    val sourceIndex = orderedSourceEpisodes.indexOf(currentSourceEpisode)
    if (sourceIndex !in orderedTargetEpisodes.indices) return null

    return orderedTargetEpisodes[sourceIndex]
}

fun isUsefulEpisodeTitle(normalizedTitle: String): Boolean {
    if (normalizedTitle.isBlank()) return false
    if (normalizedTitle.matches(Regex("episode \\d+"))) return false
    if (normalizedTitle.matches(Regex("ep \\d+"))) return false
    if (normalizedTitle.matches(Regex("e \\d+"))) return false
    return true
}

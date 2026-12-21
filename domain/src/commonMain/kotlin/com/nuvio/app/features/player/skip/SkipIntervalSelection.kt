package com.nuvio.app.features.player.skip

data class AnimeMarker(val at: Double, val name: String)

data class AnimeEpisodeMarkers(
    val number: Int?,
    val season: Int? = null,
    val baseDuration: Double? = null,
    val timestamps: List<AnimeMarker> = emptyList(),
)

fun movieSkipIntervals(credits: SkipInterval?, scene: SkipInterval?): List<SkipInterval> {
    // End-credit skipping must stop before the post-credits scene, even if data overlaps.
    val safeCredits = if (credits != null && scene != null &&
        scene.startTime < credits.endTime && scene.endTime > credits.startTime
    ) {
        credits.copy(endTime = scene.startTime).takeIf { it.endTime > it.startTime }
    } else credits
    return listOfNotNull(safeCredits, scene)
}

fun introDbInterval(
    type: String,
    startSec: Double?,
    endSec: Double?,
    startMs: Long?,
    endMs: Long?,
): SkipInterval? {
    val start = startSec ?: startMs?.let { it / 1000.0 } ?: return null
    val end = endSec ?: endMs?.let { it / 1000.0 } ?: return null
    if (!start.isFinite() || !end.isFinite() || start < 0 || end <= start) return null
    return SkipInterval(start, end, type, "introdb")
}

fun mergeSkipIntervalsByPriority(vararg providerResults: List<SkipInterval>): List<SkipInterval> {
    val chosen = LinkedHashMap<String, SkipInterval>()
    for (result in providerResults) {
        for (interval in result) {
            val category = segmentCategory(interval.type) ?: continue
            if (category !in chosen) chosen[category] = interval
        }
    }
    return chosen.values.toList()
}

/**
 * A show can hold several community entries for the same episode number, some of them incomplete.
 * Pick the entry covering the most segment categories (opening / ending / recap), then the one
 * with the most segments; on a tie the earlier entry wins.
 */
fun List<AnimeEpisodeMarkers>.bestAnimeSkipIntervals(): List<SkipInterval> =
    map { it.timestamps.toAnimeSkipIntervals(it.baseDuration) }
        .filter { it.isNotEmpty() }
        .maxWithOrNull(
            compareBy<List<SkipInterval>>(
                { intervals -> intervals.mapNotNull { segmentCategory(it.type) }.toSet().size },
                { it.size }
            )
        )
        .orEmpty()

/**
 * Anime-Skip timestamps only mark where a segment starts; each one ends where the next begins.
 * The last timestamp has no known end. Only an ending may run to the end of the episode, and only
 * when it starts in the second half of it (if the duration is known); an open-ended intro or recap
 * is dropped, since stretching it would skip the whole episode.
 */
fun List<AnimeMarker>.toAnimeSkipIntervals(baseDuration: Double? = null): List<SkipInterval> {
    val sorted = sortedBy { it.at }
    return sorted.mapIndexedNotNull { i, ts ->
        val type = when (ts.name.lowercase()) {
            "intro", "new intro" -> "op"
            "credits", "new credits" -> "ed"
            "mixed intro" -> "mixed-op"
            "mixed credits" -> "mixed-ed"
            "recap" -> "recap"
            else -> return@mapIndexedNotNull null
        }
        val next = sorted.getOrNull(i + 1)
        val endTime = when {
            next != null -> next.at.takeIf { it > ts.at } ?: return@mapIndexedNotNull null
            segmentCategory(type) == "ending" && (baseDuration == null || ts.at >= baseDuration / 2) ->
                Double.MAX_VALUE
            else -> return@mapIndexedNotNull null
        }
        SkipInterval(startTime = ts.at, endTime = endTime, type = type, provider = "animeskip")
    }
}

package com.nuvio.app.features.servers

import com.nuvio.app.features.tracking.TrackingExternalIds
import kotlin.math.abs
import kotlin.time.Instant

data class MatchRequest(
    val kind: ServerMediaKind,
    val parentId: String,
    val ids: TrackingExternalIds,
    val season: Int? = null,
    val episode: Int? = null,
    val name: String? = null,
    val year: Int? = null,
)

class LibraryIndex(entries: List<ServerIndexEntry>) {
    private val idsByItem = entries.associate { it.itemId to it.ids }
    private val itemsByKey: Map<String, Set<String>> = entries
        .flatMap { entry -> entry.ids.keys().map { it to entry.itemId } }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.toSet() }

    fun lookup(ids: TrackingExternalIds): List<String> =
        ids.keys()
            .flatMap { itemsByKey[it].orEmpty() }
            .distinct()
            .filterNot { itemId -> idsByItem[itemId]?.conflictsWith(ids) == true }
}

data class ServerIndexEntry(
    val itemId: String,
    val ids: TrackingExternalIds,
    val year: Int? = null,
)

data class ServerTitleQuery(
    val ids: TrackingExternalIds,
    val name: String?,
    val year: Int?,
    val originalName: String? = null,
)

data class ServerEpisode(
    val itemId: String,
    val premiereDate: String?,
)

fun verifiedTitleMatches(entries: List<ServerIndexEntry>, query: ServerTitleQuery): List<String> {
    val byItem = entries.associateBy { it.itemId }
    return LibraryIndex(entries).lookup(query.ids).filter { itemId ->
        val entry = byItem.getValue(itemId)
        (entry.ids.imdb != null && query.ids.imdb != null) ||
            query.year == null || entry.year == null || abs(query.year - entry.year) <= 1
    }
}

fun datesCompatible(catalogDate: String?, serverDate: String?): Boolean {
    val catalogDay = catalogDate?.epochDay() ?: return true
    val serverDay = serverDate?.epochDay() ?: return true
    return abs(catalogDay - serverDay) <= MAX_AIR_DATE_DRIFT_DAYS
}

private fun String.epochDay(): Long? =
    runCatching { Instant.parse("${take(10)}T00:00:00Z").toEpochMilliseconds() / 86_400_000L }.getOrNull()

fun TrackingExternalIds.catalogIds(): List<String> = listOfNotNull(
    imdb,
    tmdb?.let { "tmdb:$it" },
    tvdb?.let { "tvdb:$it" },
    kitsu?.let { "kitsu:$it" },
    mal?.let { "mal:$it" },
    anilist?.let { "anilist:$it" },
    anidb?.let { "anidb:$it" },
    trakt?.let { "trakt:$it" },
    simkl?.let { "simkl:$it" },
)

private fun TrackingExternalIds.keys(): List<String> = catalogIds().map { it.lowercase() }

private fun TrackingExternalIds.conflictsWith(other: TrackingExternalIds): Boolean {
    val mine = catalogIds().associateBy { it.lowercase().substringBefore(':', "imdb") }
    return other.catalogIds().any { id ->
        val existing = mine[id.lowercase().substringBefore(':', "imdb")]
        existing != null && !existing.equals(id, ignoreCase = true)
    }
}

private const val MAX_AIR_DATE_DRIFT_DAYS = 2L

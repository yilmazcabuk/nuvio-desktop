package com.nuvio.app.features.watched

import com.nuvio.app.core.time.parseZonedIsoDateTimeToEpochMs
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.watchedKey

interface WatchedRecord<T> {
    val id: String
    val type: String
    val season: Int?
    val episode: Int?
    val markedAtEpochMs: Long
    fun normalizedMarkedAt(): T
}

data class WatchedSnapshotMerge<T>(
    val items: Map<String, T>,
    val dirtyKeys: Set<String>,
)

fun <T : WatchedRecord<T>> mergeWatchedSnapshot(
    serverItems: Collection<T>,
    localItems: Collection<T>,
    dirtyKeys: Set<String>,
    acknowledgeDirtyByPresence: Boolean = false,
): WatchedSnapshotMerge<T> {
    val remoteByKey = serverItems
        .map { it.normalizedMarkedAt() }
        .associateBy { watchedItemKey(it.type, it.id, it.season, it.episode) }
        .toMutableMap()
    val localByKey = localItems
        .map { it.normalizedMarkedAt() }
        .associateBy { watchedItemKey(it.type, it.id, it.season, it.episode) }
    val remainingDirtyKeys = dirtyKeys
        .filterTo(mutableSetOf()) { key -> key in localByKey }

    remainingDirtyKeys.toList().forEach { key ->
        val localItem = localByKey.getValue(key)
        val remoteItem = remoteByKey[key]
        if (remoteItem == null) {
            remoteByKey[key] = localItem
        } else if (acknowledgeDirtyByPresence || remoteItem.markedAtEpochMs >= localItem.markedAtEpochMs) {
            remainingDirtyKeys -= key
        } else {
            remoteByKey[key] = localItem
        }
    }

    return WatchedSnapshotMerge(
        items = remoteByKey,
        dirtyKeys = remainingDirtyKeys,
    )
}

fun <T : WatchedRecord<T>> acknowledgeSuccessfulWatchedPush(
    currentItems: Map<String, T>,
    dirtyKeys: Set<String>,
    pushedItems: Collection<T>,
): Set<String> {
    val remainingDirtyKeys = dirtyKeys.toMutableSet()
    pushedItems
        .map { it.normalizedMarkedAt() }
        .forEach { pushedItem ->
            val key = watchedItemKey(
                type = pushedItem.type,
                id = pushedItem.id,
                season = pushedItem.season,
                episode = pushedItem.episode,
            )
            val currentItem = currentItems[key]?.normalizedMarkedAt()
            if (currentItem == null || currentItem.markedAtEpochMs <= pushedItem.markedAtEpochMs) {
                remainingDirtyKeys -= key
            }
        }
    return remainingDirtyKeys
}

fun normalizeWatchedMarkedAtEpochMs(value: Long): Long {
    if (value !in CompactWatchedTimestampMin..CompactWatchedTimestampMax) return value

    val raw = value.toString().padStart(14, '0')
    val year = raw.substring(0, 4).toIntOrNull() ?: return value
    val month = raw.substring(4, 6).toIntOrNull() ?: return value
    val day = raw.substring(6, 8).toIntOrNull() ?: return value
    val hour = raw.substring(8, 10).toIntOrNull() ?: return value
    val minute = raw.substring(10, 12).toIntOrNull() ?: return value
    val second = raw.substring(12, 14).toIntOrNull() ?: return value

    if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
        return value
    }

    val iso = buildString {
        append(year.toString().padStart(4, '0'))
        append('-')
        append(month.toString().padStart(2, '0'))
        append('-')
        append(day.toString().padStart(2, '0'))
        append('T')
        append(hour.toString().padStart(2, '0'))
        append(':')
        append(minute.toString().padStart(2, '0'))
        append(':')
        append(second.toString().padStart(2, '0'))
        append('Z')
    }
    return parseZonedIsoDateTimeToEpochMs(iso) ?: value
}

fun watchedItemKey(
    type: String,
    id: String,
    season: Int? = null,
    episode: Int? = null,
): String = watchedKey(
    content = WatchingContentRef(type = type, id = id),
    seasonNumber = season,
    episodeNumber = episode,
)

fun watchedItemTypeAliases(type: String): Set<String> = when (type.trim().lowercase()) {
    "movie", "film" -> setOf("movie", "film")
    "series", "show", "tv", "tvshow", "anime" -> setOf("series", "show", "tv", "tvshow", "anime")
    else -> setOf(type.trim())
}

fun watchedItemKeys(
    type: String,
    id: String,
    season: Int? = null,
    episode: Int? = null,
): Set<String> = watchedItemTypeAliases(type).mapTo(linkedSetOf()) { alias ->
    watchedItemKey(
        type = alias,
        id = id,
        season = season,
        episode = episode,
    )
}

private const val CompactWatchedTimestampMin = 19000101000000L
private const val CompactWatchedTimestampMax = 29991231235959L

private const val AMBIGUOUS_MARKER = "__ambiguous__"

fun expandedSiblingKeys(baseKeys: Set<String>, siblingMap: Map<String, Set<String>>): Set<String> =
    buildSet {
        for (key in baseKeys) {
            val contentId = extractContentIdFromWatchedKey(key) ?: continue
            val siblings = siblingMap[contentId] ?: continue
            siblings.forEach { siblingId ->
                if (siblingId != contentId && !siblingId.startsWith(AMBIGUOUS_MARKER)) {
                    val siblingKey = rebuildWatchedKeyWithSiblingId(key, siblingId)
                    if (siblingKey != null) add(siblingKey)
                }
            }
        }
    }

fun extractContentIdFromWatchedKey(key: String): String? {
    // Format: "type:contentId:season:episode"
    // Split from the end to handle contentIds with colons (like "tmdb:123")
    val parts = key.split(':')
    if (parts.size < 4) return null
    // Last two parts are season and episode (-1:-1)
    // First part is type, everything in between is contentId
    val season = parts[parts.size - 2]
    val episode = parts.last()
    if (season.toIntOrNull() == null || episode.toIntOrNull() == null) return null
    val contentId = parts.subList(1, parts.size - 2).joinToString(":")
    return contentId.takeIf { it.isNotBlank() }
}

private fun rebuildWatchedKeyWithSiblingId(originalKey: String, siblingId: String): String? {
    val parts = originalKey.split(':')
    if (parts.size < 4) return null
    val type = parts.first()
    return watchedItemKey(type = type, id = siblingId)
}

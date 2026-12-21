package com.nuvio.app.features.simkl

fun mergeDelta(
    current: List<SimklLibraryEntry>,
    delta: SimklAllItemsResponse,
): List<SimklLibraryEntry> {
    val merged = current.mapNotNull { entry -> entry.stableKey()?.let { key -> key to entry } }.toMap().toMutableMap()
    delta.presentTypes().forEach { type ->
        delta.entriesFor(type).forEach { entry ->
            entry.stableKey()?.let { key -> merged[key] = entry }
        }
    }
    return merged.values.sortedWith(simklEntryComparator)
}

fun reconcileRemovedEntries(
    current: List<SimklLibraryEntry>,
    authoritative: SimklAllItemsResponse,
): List<SimklLibraryEntry> {
    val allowedKeys = SimklMediaType.entries.flatMapTo(mutableSetOf()) { type ->
        authoritative.entriesFor(type).mapNotNull(SimklLibraryEntry::stableKey)
    }
    return current.filter { entry -> entry.stableKey() in allowedKeys }
        .sortedWith(simklEntryComparator)
}

fun hasAllItemsActivityChanged(
    previous: SimklActivities?,
    current: SimklActivities,
): Boolean {
    if (previous == null) return true
    return SimklMediaType.entries.any { type ->
        current.domain(type).hasAllItemsActivityChangedFrom(previous.domain(type))
    }
}

private fun SimklActivityDomain.hasAllItemsActivityChangedFrom(
    previous: SimklActivityDomain,
): Boolean =
    ratedAt != previous.ratedAt ||
        plantowatch != previous.plantowatch ||
        watching != previous.watching ||
        completed != previous.completed ||
        hold != previous.hold ||
        dropped != previous.dropped

fun hasRemovalActivityChanged(
    previous: SimklActivities?,
    current: SimklActivities,
): Boolean =
    previous == null ||
        SimklMediaType.entries.any { type ->
            previous.domain(type).removedFromList != current.domain(type).removedFromList
        }

fun hasPlaybackActivityChanged(
    previous: SimklActivities?,
    current: SimklActivities,
): Boolean =
    previous == null ||
        SimklMediaType.entries.any { type ->
            previous.domain(type).playback != current.domain(type).playback
        }

private val simklEntryComparator = compareBy<SimklLibraryEntry>(
    { entry -> entry.mediaType.ordinal },
    { entry -> entry.media?.title.orEmpty().lowercase() },
    { entry -> entry.stableKey().orEmpty() },
)

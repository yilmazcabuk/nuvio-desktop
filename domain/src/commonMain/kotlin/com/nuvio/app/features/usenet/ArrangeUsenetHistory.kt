package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamItem

/**
 * One upload's episodes share a binge group, so the next episode plays from the same upload
 * when binge groups are preferred: its title without the episode's number and name. A
 * season pack is its own group. A movie's release is its own group too, so reusing the
 * binge group opens the same release again.
 */
fun MatchUsenetReleases.bingeGroup(title: String?, series: Boolean = true): String? {
    val name = title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    if (!series) return "$BINGE_PREFIX|$name"
    val upload = episodeTemplate(name)?.first
        ?: name.takeIf { packSeasons(it).isNotEmpty() } ?: return null
    return "$BINGE_PREFIX|$upload"
}

private const val BINGE_PREFIX = "Built-in Usenet"

/** Direct outcomes take precedence over a sibling. Only a blank sibling demotes an untried release. */
fun arrangeUsenetHistory(
    groups: List<AddonStreamGroup>,
    groupId: String,
    unplayable: (StreamItem) -> Boolean,
    available: (StreamItem) -> Boolean,
    availableFirst: Boolean,
    sibling: (StreamItem) -> SiblingOutcome?,
    label: (StreamItem, ListedOutcome) -> StreamItem,
): List<AddonStreamGroup> = groups.map { group ->
    if (group.addonId != groupId) return@map group
    val marked = group.streams.map { stream ->
        if (!stream.isUsenet) {
            stream to 1
        } else {
            val failed = unplayable(stream)
            val good = !failed && available(stream)
            val other = if (failed || good) null else sibling(stream)
            val rank = usenetOutcomeRank(failed || other?.blank == true, good, availableFirst)
            label(stream, ListedOutcome(failed, good, other)) to rank
        }
    }
    val streams = marked.sortedBy { it.second }.map { it.first }
    if (streams == group.streams) group else group.copy(streams = streams)
}

package com.nuvio.app.features.watching.application

import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingProgressRecord
import com.nuvio.app.features.watching.domain.WatchingWatchedRecord
import com.nuvio.app.features.watching.domain.isMalformedNextUpSeedContentId
import com.nuvio.app.features.watching.domain.latestCompletedSeriesEpisode

/** Merge playback and manual history in first-seen order, including shows first seen in progress. */
fun resolveSeriesCompletions(
    progressRecords: List<WatchingProgressRecord>,
    watchedRecords: List<WatchingWatchedRecord>,
    preferFurthestEpisode: Boolean = true,
): Map<WatchingContentRef, WatchingCompletedEpisode> {
    val progressByContent = progressRecords.groupBy(WatchingProgressRecord::content)
    val watchedByContent = watchedRecords.groupBy(WatchingWatchedRecord::content)
    return buildMap {
        for (content in progressByContent.keys + watchedByContent.keys) {
            // Incomplete provider IDs cannot seed Next Up, but manual history is still authoritative.
            val progress = if (isMalformedNextUpSeedContentId(content.id)) {
                emptyList()
            } else {
                progressByContent[content].orEmpty()
            }
            val completed = latestCompletedSeriesEpisode(
                content = content,
                progressRecords = progress,
                watchedRecords = watchedByContent[content].orEmpty(),
                preferFurthestEpisode = preferFurthestEpisode,
            )
            if (completed != null) put(content, completed)
        }
    }
}

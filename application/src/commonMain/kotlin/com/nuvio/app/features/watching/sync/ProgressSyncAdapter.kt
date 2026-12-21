package com.nuvio.app.features.watching.sync

import com.nuvio.app.features.watchprogress.WatchProgressEntry

interface ProgressSyncAdapter : HistoryDeltaSource<ProgressDeltaEvent> {
    suspend fun pull(
        profileId: Int,
        sinceLastWatched: Long? = null,
        limit: Int? = null,
    ): List<ProgressSyncRecord>

    suspend fun push(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    )

    suspend fun delete(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    )
}

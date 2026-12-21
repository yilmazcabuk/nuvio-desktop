package com.nuvio.app.features.library.application

import com.nuvio.app.features.library.domain.LibraryDeltaEvent
import com.nuvio.app.features.library.domain.LibraryRecord

interface LibrarySyncPort<T : LibraryRecord, K> {
    suspend fun pullSnapshot(profileId: Int, pageSize: Int): List<T>

    suspend fun getDeltaCursor(profileId: Int): Long

    suspend fun pullDelta(profileId: Int, sinceEventId: Long, limit: Int): List<LibraryDeltaEvent<T>>

    suspend fun pushItems(profileId: Int, items: Collection<T>)

    suspend fun deleteItems(profileId: Int, keys: Collection<K>)
}

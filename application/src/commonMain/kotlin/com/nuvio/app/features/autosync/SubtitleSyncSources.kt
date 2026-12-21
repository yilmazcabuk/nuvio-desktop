package com.nuvio.app.features.autosync

import com.nuvio.app.features.audiosync.AudioSyncLock
import kotlinx.coroutines.CoroutineDispatcher

data class SubtitleDownload(val status: Int, val body: String)

data class IndexedEmbeddedTimeline(
    val tracks: List<ReferenceTrack>,
    val source: String,
    val bytesDownloaded: Long,
    val rangeRequests: Int,
    val loadMs: Long,
    val skipLiveFallbackWait: Boolean = false,
    val noSubtitleTracks: Boolean = false,
)

interface SubtitleSyncSources {
    val cpuDispatcher: CoroutineDispatcher
    val aggressiveMode: Boolean
    fun newLock(): AudioSyncLock
    fun elapsedMs(): Long
    suspend fun load(sourceUrl: String, sourceHeaders: Map<String, String>): IndexedEmbeddedTimeline?
    fun candidateTracks(sourceKey: String, preferredLanguage: String?): List<ReferenceTrack>
    suspend fun download(
        url: String,
        headers: Map<String, String>,
        maxResponseBodyBytes: Int,
        languageHint: String?,
    ): SubtitleDownload
}

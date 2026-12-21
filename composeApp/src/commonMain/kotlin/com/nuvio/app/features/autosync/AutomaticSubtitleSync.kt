package com.nuvio.app.features.autosync

import com.nuvio.app.features.audiosync.PlatformAudioSyncLock
import kotlinx.coroutines.Dispatchers

internal val autoSyncCpuDispatcher = Dispatchers.Default.limitedParallelism(2)
internal val EmbeddedSubtitleCueStore = LiveSubtitleTracks(PlatformAudioSyncLock(), ::autoSyncElapsedRealtimeMs)
internal val AutomaticSubtitleSync = SynchronizeSubtitleTimeline(PlayerSubtitleSyncSources)

private object PlayerSubtitleSyncSources : SubtitleSyncSources {
    override val cpuDispatcher get() = autoSyncCpuDispatcher
    override val aggressiveMode get() = AutoSyncPreferencesRepository.aggressiveMode.value
    override fun newLock() = PlatformAudioSyncLock()
    override fun elapsedMs() = autoSyncElapsedRealtimeMs()
    override suspend fun load(sourceUrl: String, sourceHeaders: Map<String, String>) =
        EmbeddedSubtitleTimelineLoader.load(sourceUrl = sourceUrl, sourceHeaders = sourceHeaders)

    override fun candidateTracks(sourceKey: String, preferredLanguage: String?) =
        EmbeddedSubtitleCueStore.candidateTracks(sourceKey, preferredLanguage)

    override suspend fun download(
        url: String,
        headers: Map<String, String>,
        maxResponseBodyBytes: Int,
        languageHint: String?,
    ): SubtitleDownload {
        val response = AutoSyncSubtitleHttp.get(url, headers, maxResponseBodyBytes, languageHint)
        return SubtitleDownload(response.status, response.body)
    }
}

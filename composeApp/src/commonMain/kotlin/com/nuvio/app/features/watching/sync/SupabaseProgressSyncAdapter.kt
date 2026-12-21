package com.nuvio.app.features.watching.sync

import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.sync.NuvioSyncApi
import com.nuvio.app.core.sync.NuvioSyncResource
import com.nuvio.app.core.sync.putSyncOriginClientId
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.resolvedProgressKey
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

object SupabaseProgressSyncAdapter : ProgressSyncAdapter {
    private val nuvio = NuvioSyncApi(NuvioSyncResource.Progress)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun getDeltaCursor(profileId: Int): Long {
        if (NuvioApi.isActive) return nuvio.cursor(profileId)
        val params = buildJsonObject {
            put("p_profile_id", profileId)
        }
        return SupabaseProvider.client.postgrest
            .rpc("sync_get_watch_progress_delta_cursor", params)
            .decodeAs<Long>()
    }

    override suspend fun pullDelta(
        profileId: Int,
        sinceEventId: Long,
        limit: Int,
    ): List<ProgressDeltaEvent> {
        val events = if (NuvioApi.isActive) {
            nuvio.deltas<WatchProgressDeltaSyncEntry>(profileId, sinceEventId, limit)
        } else {
            val params = buildJsonObject {
                put("p_profile_id", profileId)
                put("p_since_event_id", sinceEventId)
                put("p_limit", limit)
            }
            SupabaseProvider.client.postgrest.rpc("sync_pull_watch_progress_delta", params)
                .decodeList<WatchProgressDeltaSyncEntry>()
        }
        return events.map { event ->
            ProgressDeltaEvent(
                eventId = event.eventId,
                operation = event.operation,
                progressKey = event.progressKey,
                contentId = event.contentId,
                contentType = event.contentType,
                videoId = event.videoId,
                season = event.season,
                episode = event.episode,
                position = event.position,
                duration = event.duration,
                lastWatched = event.lastWatched,
            )
        }
    }

    override suspend fun pull(
        profileId: Int,
        sinceLastWatched: Long?,
        limit: Int?,
    ): List<ProgressSyncRecord> {
        val serverEntries = if (NuvioApi.isActive) {
            val snapshot = nuvio.snapshot<WatchProgressSyncEntry>(profileId)
            val filtered = if (sinceLastWatched == null) snapshot else snapshot.filter { it.lastWatched > sinceLastWatched }
            if (limit == null) filtered else filtered.take(limit)
        } else {
            val params = buildJsonObject {
                put("p_profile_id", profileId)
                if (sinceLastWatched != null) put("p_since_last_watched", sinceLastWatched)
                if (limit != null) put("p_limit", limit)
            }
            SupabaseProvider.client.postgrest.rpc("sync_pull_watch_progress", params)
                .decodeList<WatchProgressSyncEntry>()
        }
        return serverEntries.map { entry ->
            ProgressSyncRecord(
                progressKey = entry.progressKey,
                contentId = entry.contentId,
                contentType = entry.contentType,
                videoId = entry.videoId,
                season = entry.season,
                episode = entry.episode,
                position = entry.position,
                duration = entry.duration,
                lastWatched = entry.lastWatched,
            )
        }
    }

    override suspend fun push(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    ) {
        val syncEntries = entries.map { entry ->
            WatchProgressSyncEntry(
                contentId = entry.parentMetaId,
                contentType = entry.contentType,
                videoId = entry.videoId,
                season = entry.seasonNumber,
                episode = entry.episodeNumber,
                position = entry.lastPositionMs,
                duration = entry.durationMs,
                lastWatched = entry.lastUpdatedEpochMs,
                progressKey = entry.resolvedProgressKey(),
            )
        }
        if (NuvioApi.isActive) return nuvio.mutate(profileId, syncEntries)
        val params = buildJsonObject {
            put("p_profile_id", profileId)
            put("p_entries", json.encodeToJsonElement(syncEntries))
            putSyncOriginClientId()
        }
        SupabaseProvider.client.postgrest.rpc("sync_push_watch_progress", params)
    }

    override suspend fun delete(
        profileId: Int,
        entries: Collection<WatchProgressEntry>,
    ) {
        val progressKeys = entries.map { entry -> entry.resolvedProgressKey() }
        if (NuvioApi.isActive) return nuvio.deleteByKey(profileId, progressKeys)
        val params = buildJsonObject {
            put("p_profile_id", profileId)
            put("p_keys", json.encodeToJsonElement(progressKeys))
            putSyncOriginClientId()
        }
        SupabaseProvider.client.postgrest.rpc("sync_delete_watch_progress", params)
    }

}

@Serializable
internal data class WatchProgressSyncEntry(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    @SerialName("video_id") val videoId: String,
    val season: Int? = null,
    val episode: Int? = null,
    val position: Long = 0,
    val duration: Long = 0,
    @SerialName("last_watched") val lastWatched: Long = 0,
    @SerialName("progress_key") val progressKey: String = "",
)

@Serializable
internal data class WatchProgressDeltaSyncEntry(
    @SerialName("event_id") val eventId: Long,
    val operation: String,
    @SerialName("progress_key") val progressKey: String,
    @SerialName("content_id") val contentId: String = "",
    @SerialName("content_type") val contentType: String = "",
    @SerialName("video_id") val videoId: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val position: Long = 0,
    val duration: Long = 0,
    @SerialName("last_watched") val lastWatched: Long = 0,
)

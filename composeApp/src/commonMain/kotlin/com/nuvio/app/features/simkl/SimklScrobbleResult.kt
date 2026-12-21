package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingScrobbleAction
import com.nuvio.app.features.tracking.TrackingScrobbleEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun SimklApiResponse.toSimklScrobbleResult(
    requestedAction: TrackingScrobbleAction,
    event: TrackingScrobbleEvent,
    json: Json,
): SimklScrobbleResult {
    val payload = body
        .takeIf(String::isNotBlank)
        ?.let { value -> runCatching { json.parseToJsonElement(value).jsonObject }.getOrNull() }
        ?: JsonObject(emptyMap())
    val responseMediaType = payload.responseMediaType()
    val mediaType = responseMediaType ?: event.media.kind.toSimklMediaType()
    val responseMedia = responseMediaType
        ?.let { type -> payload.media(type, json) }
    val fallbackMedia = event.media.toSimklMedia()
    val episode = payload.episode(json, event)
    val progress = payload.doubleValue("progress")
        ?.coerceIn(0.0, 100.0)
        ?: event.progressPercent.coerceIn(0.0, 100.0)
    val outcome = when {
        isSoftSuccess && status == 409 -> SimklScrobbleOutcome.SCROBBLE
        else -> payload.stringValue("action")
            ?.toSimklScrobbleOutcome()
            ?: requestedAction.fallbackOutcome(progress)
    }
    return SimklScrobbleResult(
        outcome = outcome,
        playbackId = payload.longValue("id") ?: payload.longValue("sid"),
        progress = progress,
        mediaType = mediaType,
        media = responseMedia?.mergeMissing(fallbackMedia) ?: fallbackMedia,
        episode = episode,
        watchedAt = payload.stringValue("watched_at")
            ?.takeIf { value -> parseSimklUtcEpochMs(value) != null },
    )
}

private fun JsonObject.responseMediaType(): SimklMediaType? = when {
    get("movie") is JsonObject -> SimklMediaType.MOVIES
    get("anime") is JsonObject -> SimklMediaType.ANIME
    get("show") is JsonObject -> SimklMediaType.SHOWS
    else -> null
}

private fun JsonObject.media(type: SimklMediaType, json: Json): SimklMedia? {
    val key = when (type) {
        SimklMediaType.MOVIES -> "movie"
        SimklMediaType.SHOWS -> "show"
        SimklMediaType.ANIME -> "anime"
    }
    val value = get(key) ?: return null
    return runCatching { json.decodeFromJsonElement<StoredSimklMedia>(value).toDomain() }.getOrNull()
}

private fun JsonObject.episode(
    json: Json,
    event: TrackingScrobbleEvent,
): SimklPlaybackEpisode? {
    val responseEpisode = get("episode")
        ?.let { value ->
            runCatching { json.decodeFromJsonElement<StoredSimklPlaybackEpisode>(value).toDomain() }.getOrNull()
        }
    val fallback = event.media.episode?.let { episode ->
        SimklPlaybackEpisode(
            season = episode.season,
            number = episode.number,
            title = episode.title,
        )
    }
    val base = responseEpisode ?: fallback ?: return null
    return base.copy(
        tvdbSeason = base.tvdbSeason ?: intValue("tvdb_season"),
        tvdbNumber = base.tvdbNumber ?: intValue("tvdb_number"),
    )
}

private fun TrackingScrobbleAction.fallbackOutcome(progress: Double): SimklScrobbleOutcome =
    when (this) {
        TrackingScrobbleAction.START -> SimklScrobbleOutcome.START
        TrackingScrobbleAction.PAUSE -> SimklScrobbleOutcome.PAUSE
        TrackingScrobbleAction.STOP -> {
            if (progress >= 80.0) SimklScrobbleOutcome.SCROBBLE else SimklScrobbleOutcome.PAUSE
        }
    }

private fun String.toSimklScrobbleOutcome(): SimklScrobbleOutcome? = when (lowercase()) {
    "start" -> SimklScrobbleOutcome.START
    "pause" -> SimklScrobbleOutcome.PAUSE
    "scrobble" -> SimklScrobbleOutcome.SCROBBLE
    else -> null
}

private fun JsonObject.stringValue(key: String): String? =
    runCatching { get(key)?.jsonPrimitive?.content }
        .getOrNull()
        ?.trim()
        ?.takeIf(String::isNotEmpty)

private fun JsonObject.longValue(key: String): Long? = stringValue(key)?.toLongOrNull()

private fun JsonObject.intValue(key: String): Int? = stringValue(key)?.toIntOrNull()

private fun JsonObject.doubleValue(key: String): Double? = stringValue(key)?.toDoubleOrNull()

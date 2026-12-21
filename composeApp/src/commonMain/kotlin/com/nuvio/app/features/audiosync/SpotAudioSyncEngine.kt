package com.nuvio.app.features.audiosync

import com.nuvio.app.features.audiosync.asr.platformSpeechRuntime
import com.nuvio.app.features.autosync.AutomaticSubtitleSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun SpotAudioSyncEngine(
    reader: AudioSyncSpotReader,
    recognizers: AudioSyncRecognizers?,
    log: (String) -> Unit,
    onStatus: (AudioSyncStatus) -> Unit,
    requestSwitch: (url: String) -> Unit = {},
    downloadSubtitle: suspend (AudioSyncReference) -> String = { candidate ->
        AutomaticSubtitleSync.downloadSubtitleBody(url = candidate.url, headers = candidate.headers)
    },
): SpotAudioSyncEngine = SpotAudioSyncEngine(
    reader = reader,
    recognizers = recognizers,
    log = log,
    onStatus = onStatus,
    requestSwitch = requestSwitch,
    downloadSubtitle = downloadSubtitle,
    runtime = SpotSyncRuntime(
        speech = platformSpeechRuntime,
        cpu = Dispatchers.Default,
        io = Dispatchers.IO,
        weights = SileroVadBundle::load,
        modelDownloaded = { SubtitleSyncStatus.speechModel.value.downloaded },
        iso3Language = ::audioSyncIso3Language,
        fallback = ::fetchFallbackReferences,
    ),
)

private suspend fun fetchFallbackReferences(type: String, videoId: String): List<AudioSyncReference> {
    val canonicalType = if (type.equals("tv", ignoreCase = true)) "series" else type.lowercase()
    val url = "$OPEN_SUBTITLES_FALLBACK/subtitles/$canonicalType/$videoId.json"
    val body = AutomaticSubtitleSync.downloadSubtitleBody(url = url, headers = emptyMap())
    val array = Json.parseToJsonElement(body).jsonObject["subtitles"]?.jsonArray.orEmpty()
    return array.mapNotNull { element ->
        val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
        val subtitleUrl = item["url"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        val language = item["lang"]?.jsonPrimitive?.content.orEmpty()
        AudioSyncReference(subtitleUrl, language, emptyMap())
    }
}

private const val OPEN_SUBTITLES_FALLBACK = "https://opensubtitles-v3.strem.io"

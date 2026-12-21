package com.nuvio.app.features.audiosync

import com.nuvio.app.features.audiosync.asr.WordAnchorMatcher
import com.nuvio.app.features.autosync.AutoSyncSubtitleCueParser
import kotlin.math.abs

/** How much of the film is read ahead of playback for dialogue samples, on any network. */
enum class AudioSamplingMode {
    /** Listen during playback only. */
    OFF,

    /** Fewer spots over one connection, with a small data cap. The most a metered network gets. */
    LOW,

    /** More spots over several connections, for the fastest sync. */
    HIGH,
}

class AudioSyncReference(
    val url: String,
    val language: String,
    val headers: Map<String, String>,
)

data class SyncHandover(val key: String, val model: SubtitleSyncModel, val method: String) {
    fun forSubtitle(url: String): SyncHandover? = takeIf { it.key == url }
}

data class AudioSampleBudget(val spotCount: Int, val targetBytes: Long, val maxBytes: Long)

object SpotSyncRules {
    const val MAX_REFERENCES = 4
    private const val MAX_ALTERNATIVES = 12

    private const val MAX_FALLBACK_REFERENCES = 6

    private const val SPOT_COUNT = 4
    private const val LOW_SPOT_COUNT = 3

    private const val TARGET_SPOT_BYTES = 150L * 1_000_000L
    private const val MAX_SPOT_BYTES = 400L * 1_000_000L
    private const val LOW_SPOT_BYTES = 75L * 1_000_000L
    private const val MIN_RESUMED_SPOT_BYTES = 10L * 1_000_000L

    private const val NOTIFY_CHANGE_MS = 1_000L

    private val UNKNOWN_LANGUAGES = setOf("und", "mul", "zxx", "mis", "unknown")
    private val englishStopWords = setOf(
        "the", "and", "you", "to", "is", "it", "that", "of", "what", "this", "don't", "we", "your", "are", "have",
    )

    fun isEnglish(language: String?): Boolean {
        val value = language?.trim()?.lowercase() ?: return false
        return value == "en" || value == "eng" || value.startsWith("en-") || value.startsWith("en_") ||
            value.contains("english")
    }

    fun languageKey(language: String?): String? {
        val value = language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it !in UNKNOWN_LANGUAGES }
            ?: return null
        return value.substringBefore('-').substringBefore('_')
    }

    fun dialogueOf(body: String, url: String): List<Triple<Long, Long, String>> =
        AutoSyncSubtitleCueParser.parse(body, url).map { Triple(it.startTimeMs, it.endTimeMs, it.text) }

    fun looksEnglish(dialogue: List<Triple<Long, Long, String>>): Boolean {
        val words = dialogue.asSequence().flatMap { WordAnchorMatcher.tokenize(it.third) }.take(2_000).toList()
        if (words.size < 50) return false
        return words.count { it in englishStopWords } >= words.size * 0.15
    }

    fun isPlaylistUrl(url: String): Boolean {
        val path = urlPath(url)
        return path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    private fun urlPath(url: String): String {
        val afterScheme = url.indexOf("://").let { if (it >= 0) url.substring(it + 3) else url }
        val pathStart = afterScheme.indexOf('/')
        if (pathStart < 0) return ""
        val pathWithQuery = afterScheme.substring(pathStart)
        val end = pathWithQuery.indexOfFirst { it == '?' || it == '#' }
        return (if (end >= 0) pathWithQuery.substring(0, end) else pathWithQuery).lowercase()
    }

    fun audioIsForeign(audioLanguage: String?): Boolean {
        val language = audioLanguage?.trim()?.lowercase()
        if (language.isNullOrEmpty() || language in UNKNOWN_LANGUAGES) return false
        return !isEnglish(language)
    }

    fun englishCandidates(candidates: List<AudioSyncReference>, fallback: List<AudioSyncReference>) =
        (candidates.filter { isEnglish(it.language) } + fallback).distinctBy { it.url }

    fun englishFallback(candidates: List<AudioSyncReference>) =
        candidates.filter { isEnglish(it.language) }.take(MAX_FALLBACK_REFERENCES)

    fun alternatives(
        candidates: List<AudioSyncReference>,
        currentKey: String,
        iso3Language: (String, String) -> String?,
    ): List<AudioSyncReference> {
        val language = SubtitleCandidatePool.languageKey(candidates.firstOrNull { it.url == currentKey }?.language, iso3Language)
            ?: return emptyList()
        return candidates.filter {
            it.url != currentKey && SubtitleCandidatePool.languageKey(it.language, iso3Language) == language
        }.distinctBy { it.url }.take(MAX_ALTERNATIVES)
    }

    fun budget(mode: AudioSamplingMode, unmetered: Boolean, usedBytes: Long): AudioSampleBudget? {
        val high = mode == AudioSamplingMode.HIGH && unmetered
        val target = (if (high) TARGET_SPOT_BYTES else LOW_SPOT_BYTES) - usedBytes
        if (target < MIN_RESUMED_SPOT_BYTES) return null
        val maximum = (if (high) MAX_SPOT_BYTES else LOW_SPOT_BYTES) - usedBytes
        return AudioSampleBudget(if (high) SPOT_COUNT else LOW_SPOT_COUNT, target, maximum)
    }

    fun recognitionStatus(
        previous: SubtitleSyncModel?,
        adopted: SubtitleSyncModel,
        position: Long,
        final: Boolean,
        wasFinal: Boolean,
        scale: Double,
    ): AudioSyncStatus? {
        val offsetMs = adopted.delayUsAt(position * 1_000L) / 1_000L
        val previousOffsetMs = previous?.delayUsAt(position * 1_000L)?.div(1_000L)
        val moved = previousOffsetMs == null || abs(previousOffsetMs - offsetMs) >= NOTIFY_CHANGE_MS
        return when {
            final && wasFinal -> if (moved) AudioSyncStatus.Adjusted(offsetMs) else null
            final -> AudioSyncStatus.Synced(offsetMs, rateCorrected = scale != 1.0)
            moved -> AudioSyncStatus.Estimated(offsetMs)
            else -> null
        }
    }
}

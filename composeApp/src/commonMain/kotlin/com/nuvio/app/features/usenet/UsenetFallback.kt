package com.nuvio.app.features.usenet

import co.touchlab.kermit.Logger
import com.nuvio.app.features.streams.StreamItem
import kotlin.time.TimeSource

internal typealias UsenetFallbackSession = ResolveUsenetFallback<StreamItem>

private val preparationLog = Logger.withTag("UsenetPrepare")

internal fun UsenetFallbackSession(
    selected: StreamItem,
    orderedStreams: List<StreamItem>,
    maxAttempts: Int = 5,
    nowMs: () -> Long = ::monotonicMs,
    isEnabled: () -> Boolean = { false },
    isUnplayable: (StreamItem) -> Boolean = { false },
    messages: UsenetFallbackMessages = defaultFallbackMessages,
): UsenetFallbackSession = ResolveUsenetFallback(
    selected = selected,
    orderedStreams = orderedStreams,
    describe = { stream ->
        FallbackRelease(stream.fallbackKey(), stream.isUsenet, stream.externalUrl, stream.ytId, stream.playableDirectUrl)
    },
    describeForLog = { stream ->
        "source=\"${stream.name}\" release=\"${stream.title?.lineSequence()?.firstOrNull()}\""
    },
    log = { message -> preparationLog.i { message() } },
    maxAttempts = maxAttempts,
    nowMs = nowMs,
    isEnabled = isEnabled,
    isUnplayable = isUnplayable,
    messages = messages,
)

private val defaultFallbackMessages = UsenetFallbackMessages(
    budgetExhausted = "Usenet preparation time budget exhausted",
    timedOut = "Usenet source preparation timed out",
    playbackFailed = "Playback failed",
    tookTooLong = "Took too long to open",
    /** A few words per engine failure kind (X-Usenet-Failure). */
    reasons = mapOf(
        "missing-article" to "Articles missing on your providers",
        "hole-limit" to "Too many missing articles",
        "invalid-article" to "Damaged articles",
        "provider-authentication" to "Provider login failed",
        "provider-quota" to "Provider quota reached",
        "provider" to "Provider unavailable",
        "blank-content" to "Empty release",
    ),
)

/** Automatic fallback tried every release it could and none opened; the message says why. */
internal class UsenetFallbackExhaustedException(message: String) : Exception(message)

/**
 * Hands a selection's fallback session from the stream screen to the player that plays it. Keyed
 * by the engine URL, which names one session, so it cannot reach another title or profile.
 * Used on the main thread only, like the screens that put and take.
 */
internal object UsenetFallbackHandoff {
    private val sessions = LinkedHashMap<String, UsenetFallbackSession>()

    fun put(url: String?, session: UsenetFallbackSession) {
        if (url.isNullOrBlank()) return
        sessions[url] = session
        while (sessions.size > 4) sessions.remove(sessions.keys.first())
    }

    fun take(url: String?): UsenetFallbackSession? = url?.let(sessions::remove)
}

private val monotonicOrigin = TimeSource.Monotonic.markNow()

private fun monotonicMs(): Long = monotonicOrigin.elapsedNow().inWholeMilliseconds

private fun StreamItem.fallbackKey(): FallbackKey {
    val headers = behaviorHints.proxyHeaders?.request.orEmpty()
    return when {
        !nzbUrl.isNullOrBlank() -> FallbackKey("nzb:$nzbUrl", fileIdx, fileMustInclude, headers, nzbServers.sorted())
        !url.isNullOrBlank() -> FallbackKey(url, headers = headers)
        else -> FallbackKey("torrent:${infoHash?.lowercase().orEmpty()}", fileIdx, behaviorHints.filename)
    }
}

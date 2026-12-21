package com.nuvio.app.features.usenet

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Automatic Usenet fallback for one selection: a finite snapshot of the shown order after the
 * selected release, holding Usenet releases only. It never wraps and never retries a release
 * that failed. Torrent and other selections never fall back.
 */
class ResolveUsenetFallback<S : Any>(
    selected: S,
    orderedStreams: List<S>,
    private val describe: (S) -> FallbackRelease,
    private val describeForLog: (S) -> String = { "" },
    private val log: (() -> String) -> Unit = {},
    private val maxAttempts: Int = 5,
    private val nowMs: () -> Long,
    private val isEnabled: () -> Boolean = { false },
    /** Releases that already failed for good with these providers; trying them again only costs time. */
    private val isUnplayable: (S) -> Boolean = { false },
    private val messages: UsenetFallbackMessages,
) {
    private val selectedIsUsenet = describe(selected).isUsenet
    private var playbackUrl: String? = null
    val enabled: Boolean get() = selectedIsUsenet && isEnabled()
    private val attempted = mutableSetOf<FallbackKey>()
    private val remaining: ArrayDeque<S>
    private var preparationSpentMs = 0L
    private var engineFailed = false
    private val failedProviders = mutableSetOf<List<String>>()

    /** The last failure as the engine or the app worded it. */
    var lastFailure: Throwable? = null
        private set

    /** Why the last release failed, in a few words, for the next attempt's message. */
    var lastFailureReason: String? = null
        private set

    val budgetExhausted: Boolean get() = preparationSpentMs >= BUDGET_MS

    var attempts: Int = 0
        private set

    /** The release being prepared or played. */
    var current: S = selected
        private set

    val canAdvance: Boolean
        get() = enabled && !engineFailed && !budgetExhausted && attempts < maxAttempts.coerceIn(0, 50) &&
            remaining.any(::eligible)

    private fun eligible(stream: S): Boolean {
        val release = describe(stream)
        return release.canAutoFallback && release.key !in attempted &&
            release.key.servers !in failedProviders && !isUnplayable(stream)
    }

    init {
        val key = describe(selected).key
        val index = orderedStreams.indexOf(selected).takeIf { it >= 0 }
            ?: orderedStreams.indexOfFirst { describe(it).key == key }
        remaining = ArrayDeque(orderedStreams.drop(if (index < 0) 0 else index + 1))
        attempted += key
    }

    fun next(): S? {
        if (!canAdvance) return null
        while (attempts < maxAttempts.coerceIn(0, 50) && remaining.isNotEmpty()) {
            val candidate = remaining.removeFirst()
            if (!eligible(candidate)) continue
            attempted += describe(candidate).key
            attempts++
            current = candidate
            return candidate
        }
        return null
    }

    /** [stream] plays now; its engine URL is the one this session may replace. */
    fun resolved(stream: S) {
        attempted += describe(stream).key
        playbackUrl = describe(stream).playbackUrl
    }

    /** Whether [url] is the playback this session opened; a normal failure never reuses an older queue. */
    fun ownsPlayback(url: String?): Boolean = selectedIsUsenet && !url.isNullOrBlank() && url == playbackUrl

    fun canFallbackFrom(url: String?): Boolean = ownsPlayback(url) && canAdvance

    /** The playing release failed after it opened: the next attempt says so, not an older reason. */
    fun playbackFailed() {
        lastFailureReason = messages.playbackFailed
    }

    private fun recordFailure(stream: S, error: Throwable) {
        lastFailure = error
        lastFailureReason = messages.reason(error)
        when ((error as? UsenetPlaybackException)?.scope) {
            UsenetFailureScope.ENGINE -> engineFailed = true
            UsenetFailureScope.PROVIDER -> failedProviders += describe(stream).key.servers
            else -> Unit
        }
    }

    private class Prepared<T>(val value: T)

    /**
     * Preparation time adds up across attempts and leaves out time spent watching. The selected
     * release gets 60 s when fallback is on and each replacement 30 s, within two minutes in all.
     * With fallback off, the single release keeps the whole two minutes.
     */
    suspend fun <T> prepareCandidate(stream: S, resolve: suspend () -> T): T {
        val allowance = minOf(
            BUDGET_MS - preparationSpentMs,
            if (!enabled) BUDGET_MS else if (attempts == 0) FIRST_ALLOWANCE_MS else NEXT_ALLOWANCE_MS,
        )
        if (allowance <= 0L) throw UsenetPlaybackException(messages.budgetExhausted)
        val start = nowMs()
        fun elapsed() = nowMs() - start
        val label = "attempt=$attempts ${describeForLog(stream)}"
        log { "start $label allowanceMs=$allowance spentMs=$preparationSpentMs" }
        try {
            val prepared = withTimeoutOrNull(allowance) { Prepared(resolve()) }
                ?: throw UsenetPlaybackException(messages.timedOut)
            log { "ready $label ms=${elapsed()}" }
            return prepared.value
        } catch (cancelled: CancellationException) {
            log { "cancelled $label ms=${elapsed()}" }
            throw cancelled
        } catch (error: Exception) {
            log {
                "failed $label ms=${elapsed()} kind=${(error as? UsenetPlaybackException)?.failure ?: "-"} " +
                    "error=${error::class.simpleName}: ${redactUrls(error.message.orEmpty())}"
            }
            recordFailure(stream, error)
            throw error
        } finally {
            preparationSpentMs += elapsed().coerceAtLeast(0L)
        }
    }

    /** Prepares the following releases until one opens. Cancellation is the user's intent, never a reason to go on. */
    suspend fun resolveNext(resolve: suspend (S, Int) -> S): S? {
        while (true) {
            coroutineContext.ensureActive()
            val candidate = next() ?: return null
            try {
                val result = prepareCandidate(candidate) { resolve(candidate, attempts) }
                coroutineContext.ensureActive()
                if (!enabled) return null
                resolved(result)
                return result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Recorded by prepareCandidate; the next distinct release is tried within the budget.
            }
        }
    }

    private companion object {
        const val BUDGET_MS = 120_000L
        const val FIRST_ALLOWANCE_MS = 60_000L
        const val NEXT_ALLOWANCE_MS = 30_000L
    }
}

/** Localized descriptions supplied by the app for each fallback session. */
data class UsenetFallbackMessages(
    val budgetExhausted: String,
    val timedOut: String,
    val playbackFailed: String,
    val tookTooLong: String,
    val reasons: Map<String, String>,
) {
    /** The engine's kind when it sent a known one, else the first line of the message without URLs. */
    fun reason(error: Throwable): String? {
        reasons[(error as? UsenetPlaybackException)?.failure]?.let { return it }
        val message = error.message?.lineSequence()?.firstOrNull()?.trim()
        if (message == timedOut) return tookTooLong
        return message?.takeIf { it.isNotEmpty() }?.let { redactUrls(it).take(80) }
    }
}

/** [message] with each URL cut to its scheme and host: no path, query, key or login is kept. */
fun redactUrls(message: String): String =
    message.replace(Regex("""(https?|nntps?)://(?:[^@\s/"]*@)?([^/\s"?]+)[^\s"]*"""), "$1://$2/…").take(240)

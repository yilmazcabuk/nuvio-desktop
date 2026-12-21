package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.player.PlaybackUserAgentPolicy
import java.net.URI
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal object DesktopPlaybackUserAgent : PlaybackUserAgentPolicy(
    Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>()),
    trimHeaderNames = true,
) {
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
    const val FALLBACK_USER_AGENT = PlaybackUserAgentPolicy.FALLBACK

    fun userAgent(headers: Map<String, String>): String? =
        headers.entries
            .firstOrNull { it.key.trim().equals("User-Agent", ignoreCase = true) && it.value.isNotBlank() }
            ?.value
            ?.trim()

    fun withDefaultUserAgent(headers: Map<String, String>): Map<String, String> {
        if (userAgent(headers) != null) return headers
        return headers + ("User-Agent" to DEFAULT_USER_AGENT)
    }

    fun usesFallbackForHost(url: String, headers: Map<String, String>): Boolean =
        isFallbackUserAgentHost(url) && isBrowserUserAgent(userAgent(headers))

    fun retryHeaders(
        httpStatus: Int?,
        sentHeaders: Map<String, String>,
        requestedHeaders: Map<String, String>,
        fallbackFromHostCache: Boolean,
        alreadyRetried: Boolean,
    ): Map<String, String>? {
        if (fallbackFromHostCache) {
            return requestedHeaders.takeIf { !alreadyRetried && httpStatus in UA_REJECTION_CODES }
        }
        return if (shouldRetry(httpStatus, userAgent(sentHeaders), alreadyRetried)) {
            withFallbackUserAgent(requestedHeaders)
        } else null
    }

    override fun hostOf(url: String): String? =
        runCatching { URI(url.trim()).host }
            .getOrNull()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }
}

package com.nuvio.app.features.player

/**
 * Remembers servers that accept the player identifier after rejecting a browser.
 * Adapters supply the URL parser and a thread-safe, process-local set of host names.
 */
abstract class PlaybackUserAgentPolicy(
    protected val fallbackUaHosts: MutableSet<String>,
    private val trimHeaderNames: Boolean = false,
) {
    companion object {
        const val FALLBACK = "NuvioPlayer/1.0"
        private const val MAX_HOSTS = 64
    }

    val UA_REJECTION_CODES = setOf(428, 403)

    protected abstract fun hostOf(url: String): String?

    fun isBrowserUserAgent(userAgent: String?): Boolean =
        userAgent?.trim()?.startsWith("Mozilla/", ignoreCase = true) == true

    fun withFallbackUserAgent(headers: Map<String, String>): Map<String, String> {
        val updated = LinkedHashMap<String, String>(headers.size + 1)
        headers.forEach { (key, value) ->
            val name = if (trimHeaderNames) key.trim() else key
            if (!name.equals("User-Agent", ignoreCase = true)) updated[key] = value
        }
        updated["User-Agent"] = FALLBACK
        return updated
    }

    protected fun shouldRetry(httpStatus: Int?, userAgent: String?, alreadyRetried: Boolean): Boolean =
        !alreadyRetried && httpStatus in UA_REJECTION_CODES && isBrowserUserAgent(userAgent)

    fun isFallbackUserAgentHost(url: String): Boolean =
        hostOf(url)?.let { it in fallbackUaHosts } == true

    fun rememberFallbackUserAgentHost(url: String) {
        hostOf(url)?.let(::rememberFallbackUserAgentHostName)
    }

    fun forgetFallbackUserAgentHost(url: String) {
        hostOf(url)?.let(fallbackUaHosts::remove)
    }

    protected fun rememberFallbackUserAgentHostName(host: String) {
        if (isLoopbackHost(host)) return
        if (fallbackUaHosts.size >= MAX_HOSTS) fallbackUaHosts.clear()
        fallbackUaHosts.add(host)
    }

    protected fun isLoopbackHost(host: String): Boolean = when (host.lowercase()) {
        "127.0.0.1", "localhost", "::1", "[::1]" -> true
        else -> false
    }

    fun clearFallbackUserAgentHostsForTest() {
        fallbackUaHosts.clear()
    }
}

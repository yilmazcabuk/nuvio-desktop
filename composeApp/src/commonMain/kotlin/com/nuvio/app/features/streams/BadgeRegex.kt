package com.nuvio.app.features.streams

/**
 * Compiles a badge filter's [pattern], or returns null when it isn't valid. iOS uses the system
 * regex engine, which matches a large badge pack many times faster than Kotlin/Native's [Regex].
 */
internal expect fun compileBadgeRegex(pattern: String): BadgeRegex?

internal fun kotlinBadgeRegex(pattern: String): BadgeRegex? {
    val regex = runCatching { Regex(pattern) }.getOrNull() ?: return null
    return BadgeRegex { input -> regex.containsMatchIn(input) }
}

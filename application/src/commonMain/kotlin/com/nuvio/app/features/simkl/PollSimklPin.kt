package com.nuvio.app.features.simkl

import kotlinx.coroutines.delay

/** A replacement sign-in or profile change invalidates the result of an outstanding request. */
suspend fun pollSimklPin(
    intervalSeconds: Int?,
    isCurrent: () -> Boolean,
    expiresAt: () -> Long?,
    now: () -> Long,
    poll: suspend () -> SimklPinPollResult,
    onPending: () -> Unit,
): SimklPinPollResult? {
    val intervalMs = (intervalSeconds?.coerceAtLeast(1) ?: 5) * 1_000L
    while (isCurrent()) {
        if (isSimklPinAuthorizationExpired(expiresAt(), now())) return SimklPinPollResult.Gone
        delay(intervalMs)
        if (!isCurrent()) return null
        if (isSimklPinAuthorizationExpired(expiresAt(), now())) return SimklPinPollResult.Gone
        val result = poll()
        if (!isCurrent()) return null
        if (result != SimklPinPollResult.Pending) return result
        onPending()
    }
    return null
}

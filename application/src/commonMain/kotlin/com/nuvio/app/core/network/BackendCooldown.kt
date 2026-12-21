package com.nuvio.app.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

class BackendCooldown(
    private val currentTimeMillis: () -> Long,
    private val parseDate: (String) -> Long? = { null },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    private val cooldownUntilEpochMs = MutableStateFlow(0L)

    fun record(retryAfterHeader: String?) {
        val now = currentTimeMillis()
        val delayMs = retryAfterDelay(
            parseDate = parseDate,
            retryAfterHeader = retryAfterHeader,
            nowEpochMs = now,
        )
        val candidate = saturatedAdd(now, delayMs)
        while (true) {
            val current = cooldownUntilEpochMs.value
            if (candidate <= current || cooldownUntilEpochMs.compareAndSet(current, candidate)) return
        }
    }

    suspend fun awaitPermission() {
        while (true) {
            val waitMs = cooldownUntilEpochMs.value - currentTimeMillis()
            if (waitMs <= 0L) return
            pause(waitMs)
        }
    }

    fun clear() {
        cooldownUntilEpochMs.value = 0L
    }
}

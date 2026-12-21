package com.nuvio.app.features.notifications

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

data class NotificationAuthorization(val enabled: Boolean, val granted: Boolean)

class EpisodeNotificationScheduler<T>(
    private val enabled: () -> Boolean,
    private val authorized: suspend () -> Boolean,
    private val upcoming: suspend () -> List<T>,
    private val schedule: suspend (List<T>) -> Boolean,
    private val cancel: suspend () -> Unit,
) {
    private val mutex = Mutex()
    @Volatile private var scheduled: List<T>? = null

    fun invalidate() {
        scheduled = null
    }

    suspend fun clear() = mutex.withLock {
        invalidate()
        cancel()
    }

    suspend fun refresh(): NotificationAuthorization? = mutex.withLock {
        val granted = authorized()
        val state = NotificationAuthorization(enabled(), granted)
        if (!state.enabled || !granted) {
            invalidate()
            cancel()
            return@withLock state
        }
        val requests = withTimeoutOrNull(15_000L) { upcoming() } ?: return@withLock null
        if (requests != scheduled) scheduled = requests.takeIf { schedule(it) }
        state
    }
}

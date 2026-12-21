package com.nuvio.app.features.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Retry an unusable resume once, closing the old response before starting a full transfer. */
suspend fun <T> resumeDownload(
    offset: Long,
    request: suspend (Long) -> T,
    mustRestart: (T) -> Boolean,
    discard: (T) -> Unit,
): Pair<Long, T> {
    val response = request(offset)
    if (offset == 0L || !mustRestart(response)) return offset to response
    discard(response)
    return 0L to request(0L)
}

/** A dropped connection is retried in place. Cancellation must reach the native task handle. */
suspend fun <T> retryInterruptedDownload(
    bytesOnDisk: () -> Long,
    transient: (Throwable) -> Boolean,
    transfer: suspend () -> T,
): T {
    val budget = DownloadRetryBudget()
    while (true) {
        val before = bytesOnDisk()
        try {
            return transfer()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (!transient(failure)) throw failure
            delay(budget.nextDelayMs(bytesOnDisk() > before) ?: throw failure)
        }
    }
}

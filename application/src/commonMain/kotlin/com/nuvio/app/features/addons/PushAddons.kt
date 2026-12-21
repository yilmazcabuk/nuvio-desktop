package com.nuvio.app.features.addons

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keep the last pending edit for each profile. A session may end during the debounce. */
class PushAddons(
    private val scope: CoroutineScope,
    private val allowed: () -> Boolean,
    private val save: suspend (Int, List<ManagedAddon>) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    private val pending = MutableStateFlow<Map<Int, Job>>(emptyMap())

    fun schedule(profileId: Int, addons: List<ManagedAddon>) {
        if (!allowed()) return
        val snapshot = addons.distinctBy(ManagedAddon::manifestUrl)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                delay(500L)
                if (allowed()) save(profileId, snapshot)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                failed(error)
            }
        }
        val previous = pending.getAndUpdate { it + (profileId to job) }[profileId]
        job.invokeOnCompletion {
            pending.update { if (it[profileId] === job) it - profileId else it }
        }
        previous?.cancel()
        job.start()
    }

    fun cancelAll() {
        pending.getAndUpdate { emptyMap() }.values.forEach(Job::cancel)
    }
}

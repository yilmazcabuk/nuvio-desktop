package com.nuvio.app.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DeviceLinkAuthState {
    data object Idle : DeviceLinkAuthState
    data object Starting : DeviceLinkAuthState
    data class Waiting(
        val code: String,
        val verificationUrl: String?,
        val isCompleting: Boolean = false,
    ) : DeviceLinkAuthState
    data class Failed(val reason: DeviceLinkAuthFailure) : DeviceLinkAuthState
}

enum class DeviceLinkAuthFailure {
    Start,
    Expired,
    Complete,
}

class DeviceLinkAuthException(
    val reason: DeviceLinkAuthFailure,
    cause: Throwable? = null,
) : Exception(reason.name, cause)

enum class DeviceLinkStatus { Pending, Approved, Expired }

/** The adapter retains device credentials and the server chosen when starting the challenge. */
class DeviceChallenge(
    val code: String,
    val verificationUrl: String?,
    val pollIntervalSeconds: Int,
    val isCurrent: () -> Boolean,
    val poll: suspend () -> DeviceLinkStatus,
    val complete: suspend () -> Unit,
)

class LinkDevice(
    private val scope: CoroutineScope,
    private val request: suspend () -> DeviceChallenge,
    private val onFailure: (Throwable) -> Unit,
) {
    private val _state = MutableStateFlow<DeviceLinkAuthState>(DeviceLinkAuthState.Idle)
    val state: StateFlow<DeviceLinkAuthState> = _state.asStateFlow()
    private val active = MutableStateFlow<Job?>(null)

    fun start() {
        val current = _state.value
        if (current is DeviceLinkAuthState.Starting || current is DeviceLinkAuthState.Waiting) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                publish(DeviceLinkAuthState.Starting)
                awaitApproval(request())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                onFailure(error)
                val failure = (error as? DeviceLinkAuthException)?.reason ?: DeviceLinkAuthFailure.Start
                publish(DeviceLinkAuthState.Failed(failure))
            }
        }
        if (!active.compareAndSet(null, job)) {
            job.cancel()
            return
        }
        job.invokeOnCompletion { active.compareAndSet(job, null) }
        job.start()
    }

    fun cancel() {
        active.getAndUpdate { null }?.cancel()
        _state.update { if (active.value == null) DeviceLinkAuthState.Idle else it }
    }

    private suspend fun publish(next: DeviceLinkAuthState) {
        val context = currentCoroutineContext()
        _state.update { previous ->
            context.ensureActive()
            if (active.value === context[Job]) next else previous
        }
    }

    private suspend fun awaitApproval(challenge: DeviceChallenge) {
        currentCoroutineContext().ensureActive()
        val waiting = DeviceLinkAuthState.Waiting(challenge.code, challenge.verificationUrl)
        publish(waiting)
        var failures = 0
        val interval = challenge.pollIntervalSeconds.coerceIn(2, 10) * 1_000L
        repeat(MAX_POLLS) {
            delay(interval)
            if (!challenge.isCurrent()) {
                publish(DeviceLinkAuthState.Idle)
                return
            }
            val status = try {
                challenge.poll()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (++failures >= MAX_FAILURES) throw error
                return@repeat
            }
            currentCoroutineContext().ensureActive()
            failures = 0
            when (status) {
                DeviceLinkStatus.Pending -> Unit
                DeviceLinkStatus.Approved -> {
                    if (!challenge.isCurrent()) {
                        publish(DeviceLinkAuthState.Idle)
                        return
                    }
                    publish(waiting.copy(isCompleting = true))
                    currentCoroutineContext().ensureActive()
                    challenge.complete()
                    return
                }
                DeviceLinkStatus.Expired -> throw DeviceLinkAuthException(DeviceLinkAuthFailure.Expired)
            }
        }
        throw DeviceLinkAuthException(DeviceLinkAuthFailure.Expired)
    }

    private companion object {
        const val MAX_FAILURES = 3
        const val MAX_POLLS = 120
    }
}

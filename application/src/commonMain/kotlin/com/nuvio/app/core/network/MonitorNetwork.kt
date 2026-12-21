package com.nuvio.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NetworkStatusUiState(
    val condition: NetworkCondition = NetworkCondition.Unknown,
) {
    val isOnline: Boolean
        get() = condition == NetworkCondition.Online

    val isOfflineLike: Boolean
        get() = condition.isOfflineLike
}

/** Both probes belong to the server selected when the check started. */
class NetworkProbes(
    private val target: NetworkTarget,
    private val backend: suspend () -> Boolean,
    private val internet: suspend () -> Boolean,
) {
    suspend fun check(): NetworkCondition {
        if (target == NetworkTarget.HostedService && !internet()) return NetworkCondition.NoInternet
        if (backend()) return NetworkCondition.Online
        if (target == NetworkTarget.PublicServer && !internet()) return NetworkCondition.NoInternet
        return NetworkCondition.ServersUnreachable
    }
}

class MonitorNetwork(
    private val scope: CoroutineScope,
    private val probes: () -> NetworkProbes,
) {
    private enum class Phase { New, Idle, Running, Repeat, Confirm }

    private val phase = MutableStateFlow(Phase.New)
    private val foreground = MutableStateFlow<Job?>(null)
    private val state = MutableStateFlow(NetworkStatusUiState())
    val uiState: StateFlow<NetworkStatusUiState> = state.asStateFlow()

    fun ensureStarted() {
        if (phase.compareAndSet(Phase.New, Phase.Running)) launchProbe(false)
    }

    fun requestForegroundRefresh() {
        ensureStarted()
        val next = scope.launch(start = CoroutineStart.LAZY) {
            delay(6_000L)
            requestRefresh(force = true, confirmFailures = true)
        }
        foreground.getAndUpdate { next }?.cancel()
        next.start()
    }

    fun requestRefresh(force: Boolean = false, confirmFailures: Boolean = false) {
        val previous = phase.getAndUpdate {
            when {
                it == Phase.New || it == Phase.Idle -> Phase.Running
                !force || it == Phase.Confirm -> it
                confirmFailures -> Phase.Confirm
                else -> Phase.Repeat
            }
        }
        if (previous == Phase.New || previous == Phase.Idle) launchProbe(confirmFailures)
    }

    private fun launchProbe(confirmFailures: Boolean) {
        scope.launch {
            var confirm = confirmFailures
            try {
                while (true) {
                    probe(confirm)
                    val previous = phase.getAndUpdate { if (it == Phase.Running) Phase.Idle else Phase.Running }
                    if (previous == Phase.Running) return@launch
                    confirm = previous == Phase.Confirm
                }
            } catch (failure: Throwable) {
                phase.value = Phase.Idle
                throw failure
            }
        }
    }

    private suspend fun probe(confirm: Boolean) {
        val previous = state.value.condition
        if (previous == NetworkCondition.Unknown) state.value = NetworkStatusUiState(NetworkCondition.Checking)
        var next = probes().check()
        if (confirm && previous == NetworkCondition.Online && next.isOfflineLike) {
            delay(2_000L)
            next = probes().check()
        }
        state.value = NetworkStatusUiState(next)
    }
}

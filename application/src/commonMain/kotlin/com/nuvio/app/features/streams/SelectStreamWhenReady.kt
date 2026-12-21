package com.nuvio.app.features.streams

import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One autoplay decision shared by source callbacks and the timeout, even if both finish together. */
class SelectStreamWhenReady<S>(
    private val enabled: Boolean,
    private val preferContinuation: Boolean,
    private val streams: () -> List<S>,
    private val continuation: (List<S>) -> S?,
    private val sourcesLoaded: () -> Boolean,
    private val evaluate: (bingeGroupOnly: Boolean) -> AutoPlayEvaluation<S>,
    private val onDecision: (AutoPlayEvaluation<S>) -> Unit,
) {
    private val decided = MutableStateFlow(false)
    @Volatile private var timeoutElapsed = false

    fun start(scope: CoroutineScope, timeoutSeconds: Int): Job? {
        streamsChanged()
        if (!enabled || decided.value) return null
        if (timeoutSeconds <= 0 || timeoutSeconds == Int.MAX_VALUE) {
            timeoutElapsed = true
            if (timeoutSeconds <= 0) return null
            // Unlimited selection tries each response immediately but still dismisses a stuck picker.
            return scope.launch {
                delay(60_000L)
                finish()
            }
        }
        return scope.launch {
            delay(timeoutSeconds * 1_000L)
            timeoutElapsed = true
            if (!decided.value && streams().isNotEmpty()) {
                val result = evaluate(false)
                if (result.stream != null || !result.hasPendingDebridCandidate) settle(result)
            }
        }
    }

    fun streamsChanged() {
        if (!enabled || decided.value) return
        if (preferContinuation && !timeoutElapsed) {
            val available = streams()
            continuation(available)?.let { return settle(AutoPlayEvaluation(it, available)) }
        }
        val early = when {
            timeoutElapsed -> evaluate(false)
            preferContinuation -> evaluate(true)
            else -> null
        }
        if (early?.stream != null) settle(early)
        else if (sourcesLoaded()) settle(evaluate(false))
    }

    fun finish() {
        if (enabled && !decided.value) settle(evaluate(false))
    }

    private fun settle(result: AutoPlayEvaluation<S>) {
        if (decided.compareAndSet(false, true)) onDecision(result)
    }
}

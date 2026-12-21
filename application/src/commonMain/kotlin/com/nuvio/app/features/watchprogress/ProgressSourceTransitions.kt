package com.nuvio.app.features.watchprogress

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Protects synchronous account resets and the launch of each refresh against each other. */
interface TransitionLock {
    fun <T> locked(action: () -> T): T
}

data class ProgressTransitionResult<S : Any>(
    val requestedSource: S,
    val effectiveSource: S,
    val progressRefreshed: Boolean,
    val watchedHistoryRefreshed: Boolean,
) {
    val succeeded: Boolean
        get() = progressRefreshed && watchedHistoryRefreshed
}

data class ProgressSourceContext<S : Any>(
    val profileId: Int,
    val requestedSource: S,
    val effectiveSource: S,
    val isNuvioAuthenticated: Boolean,
)

fun <S : Any> resolveSerializedWatchProgressContext(
    queuedContext: ProgressSourceContext<S>,
    currentContext: ProgressSourceContext<S>,
): ProgressSourceContext<S>? = currentContext.takeIf {
    it.profileId == queuedContext.profileId
}

class ProgressSourceTransitions<S : Any>(
    private val lifecycle: TransitionLock,
    private val currentAppliedSource: () -> S? = { null },
    private val invalidateCache: (profileId: Int, source: S) -> Unit,
    private val activateProgressSource: (S) -> Unit,
    private val activateWatchedSource: (S) -> Unit,
    private val refreshProgress: suspend (
        profileId: Int,
        source: S,
        sourceChanged: Boolean,
        force: Boolean,
    ) -> Boolean,
    private val refreshWatched: suspend (
        profileId: Int,
        source: S,
        force: Boolean,
    ) -> Boolean,
) {
    private val transitionMutex = Mutex()
    private var lifecycleGeneration: Long = 0L
    private var lastAppliedContext: ProgressSourceContext<S>? = null

    fun currentGeneration(): Long = lifecycle.locked {
        lifecycleGeneration
    }

    suspend fun transition(
        context: ProgressSourceContext<S>,
        refreshIfUnchanged: Boolean,
        forceSnapshot: Boolean,
        transitionGeneration: Long = currentGeneration(),
    ): ProgressTransitionResult<S> = transitionMutex.withLock {
        val (previousContext, sourceChanged) = lifecycle.locked {
            ensureCurrentGeneration(transitionGeneration)
            val previous = lastAppliedContext
            val currentSourceDiffers = currentAppliedSource()
                ?.let { appliedSource -> appliedSource != context.effectiveSource }
                ?: false
            val lastSuccessfulContextDiffers = previous?.let { successfulContext ->
                successfulContext.profileId != context.profileId ||
                    successfulContext.effectiveSource != context.effectiveSource
            } ?: false
            val changed = currentSourceDiffers || lastSuccessfulContextDiffers

            if (changed) {
                invalidateCache(context.profileId, context.effectiveSource)
            }
            activateWatchedSource(context.effectiveSource)
            activateProgressSource(context.effectiveSource)
            previous to changed
        }

        if (!refreshIfUnchanged && !sourceChanged && previousContext == context) {
            return@withLock ProgressTransitionResult(
                requestedSource = context.requestedSource,
                effectiveSource = context.effectiveSource,
                progressRefreshed = true,
                watchedHistoryRefreshed = true,
            )
        }

        val (progressRefreshed, watchedHistoryRefreshed) = coroutineScope {
            val progress = lifecycle.locked {
                ensureCurrentGeneration(transitionGeneration)
                async(start = CoroutineStart.UNDISPATCHED) {
                    runRefresh {
                        refreshProgress(
                            context.profileId,
                            context.effectiveSource,
                            sourceChanged,
                            forceSnapshot,
                        )
                    }
                }
            }
            val watched = lifecycle.locked {
                ensureCurrentGeneration(transitionGeneration)
                async(start = CoroutineStart.UNDISPATCHED) {
                    runRefresh {
                        refreshWatched(
                            context.profileId,
                            context.effectiveSource,
                            forceSnapshot,
                        )
                    }
                }
            }
            progress.await() to watched.await()
        }

        if (progressRefreshed && watchedHistoryRefreshed) {
            lifecycle.locked {
                ensureCurrentGeneration(transitionGeneration)
                lastAppliedContext = context
            }
        } else {
            lifecycle.locked {
                ensureCurrentGeneration(transitionGeneration)
            }
        }
        ProgressTransitionResult(
            requestedSource = context.requestedSource,
            effectiveSource = context.effectiveSource,
            progressRefreshed = progressRefreshed,
            watchedHistoryRefreshed = watchedHistoryRefreshed,
        )
    }

    fun reset() = lifecycle.locked {
        lifecycleGeneration += 1L
        lastAppliedContext = null
    }

    private fun ensureCurrentGeneration(expectedGeneration: Long) {
        if (expectedGeneration != lifecycleGeneration) {
            throw CancellationException("Watch progress source transition belongs to a cleared account")
        }
    }

    private suspend fun runRefresh(block: suspend () -> Boolean): Boolean =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            false
        }
}

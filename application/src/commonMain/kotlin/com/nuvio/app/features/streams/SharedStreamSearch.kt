package com.nuvio.app.features.streams

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One independent source can report multiple updates before completing. */
fun interface StreamSearchTask<R> {
    suspend fun load(report: (R) -> Unit)
}

/**
 * Keeps source searches alive independently of the screens that show them, so the stream screen,
 * the player's sources panel and the next-episode search share one search per title and episode.
 * A search in progress is joined, and a finished one is reused for a short time. Results are
 * memory-only because addon links may expire.
 */
class SharedStreamSearch<R>(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long,
    private val hasStreams: (R) -> Boolean,
    private val onJoin: (StreamSearchKey) -> Unit = {},
) {
    private companion object {
        const val COMPLETED_TTL_MS = 15 * 60 * 1_000L
        const val MAX_SESSIONS = 12
    }

    private val mutex = Mutex()
    private val sessions = LinkedHashMap<StreamSearchKey, Session<R>>()

    private data class Progress<R>(
        val completions: List<R> = emptyList(),
        val isComplete: Boolean = false,
    )

    private class Session<R> {
        val progress = MutableStateFlow(Progress<R>())
        var job: Job? = null
        var completedAtMs: Long? = null
    }

    /**
     * Emits every result of the search for [key], first the ones that already arrived and
     * then new ones, and completes when the search ends. A new search starts only when none is
     * held for the same request or [forceRefresh] is set.
     */
    fun search(
        key: StreamSearchKey,
        tasks: () -> List<StreamSearchTask<R>>,
        forceRefresh: Boolean,
    ): Flow<R> = flow {
        val session = acquire(key, tasks, forceRefresh)
        var emitted = 0
        emitAll(
            session.progress.transformWhile { progress ->
                while (emitted < progress.completions.size) {
                    emit(progress.completions[emitted])
                    emitted++
                }
                !progress.isComplete
            },
        )
    }

    /** Drops every held search, for example after the source setup or the profile changed. */
    suspend fun clear() = mutex.withLock {
        sessions.values.forEach { it.cancel() }
        sessions.clear()
    }

    private suspend fun acquire(
        key: StreamSearchKey,
        tasks: () -> List<StreamSearchTask<R>>,
        forceRefresh: Boolean,
    ): Session<R> {
        var created: Session<R>? = null
        val selected = mutex.withLock {
            removeExpiredLocked()
            removeObsoleteLocked(key)
            if (forceRefresh) {
                sessions.remove(key)?.cancel()
            } else {
                sessions[key]?.let { existing ->
                    onJoin(key)
                    return@withLock existing
                }
            }
            Session<R>().also { session ->
                session.job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        coroutineScope {
                            tasks().forEach { task ->
                                launch {
                                    task.load { completion ->
                                        session.progress.update { progress ->
                                            if (progress.isComplete) progress
                                            else progress.copy(completions = progress.completions + completion)
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        withContext(NonCancellable) { complete(key, session) }
                    }
                }
                sessions[key] = session
                trimLocked()
                created = session
            }
        }
        withContext(NonCancellable) { created?.job?.start() }
        return selected
    }

    private suspend fun complete(key: StreamSearchKey, session: Session<R>) {
        mutex.withLock {
            session.progress.update { it.copy(isComplete = true) }
            if (sessions[key] !== session) return@withLock
            val hasResults = session.progress.value.completions.any(hasStreams)
            if (hasResults) session.completedAtMs = nowMs() else sessions.remove(key)
        }
    }

    private fun removeExpiredLocked() {
        val now = nowMs()
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            val completedAt = session.completedAtMs ?: continue
            if (now - completedAt >= COMPLETED_TTL_MS) {
                iterator.remove()
                session.cancel()
            }
        }
    }

    /** Another profile's searches, and searches for the same episode with an older source setup, are dropped. */
    private fun removeObsoleteLocked(requested: StreamSearchKey) {
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val (existing, session) = iterator.next()
            val otherProfile = existing.profileId != requested.profileId
            val sameEpisode = existing.type == requested.type &&
                existing.videoId == requested.videoId &&
                existing.season == requested.season &&
                existing.episode == requested.episode
            if (otherProfile || (sameEpisode && existing.sourceConfiguration != requested.sourceConfiguration)) {
                iterator.remove()
                session.cancel()
            }
        }
    }

    private fun trimLocked() {
        while (sessions.size > MAX_SESSIONS) {
            val oldest = sessions.entries.iterator()
            if (!oldest.hasNext()) return
            val session = oldest.next().value
            oldest.remove()
            session.cancel()
        }
    }

    private fun Session<R>.cancel() {
        progress.update { it.copy(isComplete = true) }
        job?.cancel()
    }
}

package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.epochMs
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal fun StreamRankingEngine(profile: StreamRankingProfile): StreamRankingEngine =
    StreamRankingEngine(profile, ::isValidRankingPattern) { pattern -> UserPattern(pattern)::containsMatchIn }

internal fun <T> StreamRankingEngine.rank(candidates: List<StreamRankingCandidate<T>>): List<StreamRankingResult<T>> =
    rank(candidates, epochMs())

/** A small process cache; editing a profile replaces its compiled matchers instead of growing it forever. */
internal object StreamRankingEngines {
    private val lock = SynchronizedObject()
    /** Least recently used first. */
    private val engines = LinkedHashMap<StreamRankingProfile, StreamRankingEngine>()

    fun get(profile: StreamRankingProfile): StreamRankingEngine = synchronized(lock) {
        val engine = engines.remove(profile) ?: StreamRankingEngine(profile)
        engines[profile] = engine
        if (engines.size > 8) engines.remove(engines.keys.first())
        engine
    }
}

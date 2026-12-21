package com.nuvio.app.features.usenet

import co.touchlab.kermit.Logger
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.epochMs
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Where [UnplayableReleases] persists; the app uses private platform preferences. */
internal interface UnplayableReleaseStorage {
    fun load(): String?
    fun save(value: String)
    /** Changes when the stored list is cleared from outside, so a loaded copy is dropped. */
    val generation: Int get() = 0
}

@Serializable
private data class StoredRelease(
    val kind: String,
    val at: Long,
    val providers: String,
    val episode: Int? = null,
    val posted: Long? = null,
)

internal class UnplayableReleases(
    private val storage: UnplayableReleaseStorage,
    /** Bumped when a release is remembered; the app hands in one that exists before this does. */
    private val changes: MutableStateFlow<Int> = MutableStateFlow(0),
    private val now: () -> Long = ::epochMs
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = SynchronizedObject()
    /** Increments when a release is remembered, so a shown result list can be arranged again. */
    val revision: StateFlow<Int> = changes.asStateFlow()
    private var loaded: UsenetReleaseHistory? = null
    private var loadedGeneration = 0

    private val history: UsenetReleaseHistory
        get() {
            loaded?.takeIf { loadedGeneration == storage.generation }?.let { return it }
            loadedGeneration = storage.generation
            val entries = runCatching { json.decodeFromString<Map<String, StoredRelease>>(storage.load() ?: "{}") }
                .getOrDefault(emptyMap()).mapValues { (_, entry) ->
                    ReleaseHistoryEntry(entry.kind, entry.at, entry.providers, entry.episode, entry.posted)
                }
            return UsenetReleaseHistory(entries, NewznabProtocol, UsenetText::sha256Hex, now).also { loaded = it }
        }

    private fun save(current: UsenetReleaseHistory) {
        storage.save(json.encodeToString(current.snapshot().mapValues { (_, entry) ->
            StoredRelease(entry.kind, entry.at, entry.providers, entry.episode, entry.posted)
        }))
        changes.value += 1
    }

    fun record(nzbUrl: String?, title: String?, size: Long?, servers: List<String>, kind: String?, posted: Long? = null): Unit = synchronized(lock) {
        val current = history
        if (current.record(nzbUrl, title, size, servers, kind, posted)) {
            save(current)
            runCatching { Logger.withTag("UsenetUnplayable").i { "remembered kind=$kind release=\"${title?.lineSequence()?.firstOrNull()}\" size=${size ?: 0}" } }
        }
    }

    fun recordPlayed(nzbUrl: String?, title: String?, size: Long?, servers: List<String>, posted: Long? = null): Unit = synchronized(lock) {
        val current = history
        if (current.recordPlayed(nzbUrl, title, size, servers, posted)) save(current)
    }

    fun contains(nzbUrl: String?, title: String?, size: Long?, servers: List<String>, posted: Long? = null): Boolean =
        outcome(nzbUrl, title, size, servers, posted).failed

    /** Whether the release showed its first frame with these providers recently. */
    fun played(nzbUrl: String?, title: String?, size: Long?, servers: List<String>, posted: Long? = null): Boolean =
        outcome(nzbUrl, title, size, servers, posted).played

    fun outcome(nzbUrl: String?, title: String?, size: Long?, servers: List<String>, posted: Long? = null): ReleaseOutcome =
        synchronized(lock) { history.outcome(nzbUrl, title, size, servers, posted) }

    fun sibling(title: String?, servers: List<String>, posted: Long?): SiblingOutcome? =
        synchronized(lock) { history.sibling(title, servers, posted) }

    fun sibling(stream: StreamItem): SiblingOutcome? = sibling(stream.title, stream.nzbServers, stream.publishedAt)

    fun record(stream: StreamItem, kind: String?) =
        record(stream.nzbUrl, stream.title, stream.behaviorHints.videoSize, stream.nzbServers, kind, stream.publishedAt)

    fun contains(stream: StreamItem): Boolean =
        contains(stream.nzbUrl, stream.title, stream.behaviorHints.videoSize, stream.nzbServers, stream.publishedAt)

    fun recordPlayed(stream: StreamItem) =
        recordPlayed(stream.nzbUrl, stream.title, stream.behaviorHints.videoSize, stream.nzbServers, stream.publishedAt)

    fun played(stream: StreamItem): Boolean =
        played(stream.nzbUrl, stream.title, stream.behaviorHints.videoSize, stream.nzbServers, stream.publishedAt)

    companion object {
        val KINDS = UsenetReleaseHistory.KINDS
    }
}

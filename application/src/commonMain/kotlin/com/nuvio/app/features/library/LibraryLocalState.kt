package com.nuvio.app.features.library

import com.nuvio.app.features.library.domain.libraryItemKey
import com.nuvio.app.features.library.domain.reconcileLibraryDelta
import com.nuvio.app.features.library.domain.reconcileLibrarySnapshot
import com.nuvio.app.features.library.sync.LibraryDeltaEvent
import com.nuvio.app.features.library.sync.LibrarySyncKey
import com.nuvio.app.features.library.sync.toLibrarySyncKey
import com.nuvio.app.core.sync.TransitionLock
import kotlinx.coroutines.Job

data class LibraryProfileToken(
    val profileId: Int,
    val generation: Long,
)

data class LibraryLocalSnapshot(
    val token: LibraryProfileToken,
    val revision: Long,
    val contentRevision: Long,
    val hasLoaded: Boolean,
    val isLoading: Boolean,
    val items: List<LibraryItem>,
    val deltaCursorEventId: Long,
    val deltaInitialized: Boolean,
    val pendingUpsertKeys: List<LibrarySyncKey>,
    val pendingDeleteKeys: List<LibrarySyncKey>,
) {
    val hasPendingPush: Boolean
        get() = pendingUpsertKeys.isNotEmpty() || pendingDeleteKeys.isNotEmpty()
}

data class LibraryStateTransition(
    val snapshot: LibraryLocalSnapshot,
    val detachedPushJob: Job?,
)

data class LibraryLocalMutation(
    val snapshot: LibraryLocalSnapshot,
    val affectedCount: Int,
)

data class LibraryLocalToggleResult(
    val snapshot: LibraryLocalSnapshot,
    val isSaved: Boolean,
)

data class LibraryServerItemsApplyResult(
    val snapshot: LibraryLocalSnapshot,
    val preservedLocalItems: Boolean,
)

data class LibraryPushJobInstallResult(
    val installed: Boolean,
    val detachedPushJob: Job?,
)

/**
 * Owns the profile-scoped local-library state behind one lock.
 *
 * Callers only receive copied item lists, so sorting or serializing a snapshot never traverses
 * the live mutable map while another thread replaces or edits it.
 */
class LibraryLocalState(private val lock: TransitionLock) {

    private var hasLoaded = false
    private var currentProfileId = 1
    private var profileGeneration = 0L
    private var revision = 0L
    private var contentRevision = 0L
    private var isLoading = false
    private var itemsById: MutableMap<String, LibraryItem> = mutableMapOf()
    private var deltaCursorEventId = 0L
    private var deltaInitialized = false
    private var pendingUpsertKeysByKey: MutableMap<String, LibrarySyncKey> = mutableMapOf()
    private var pendingDeleteKeysByKey: MutableMap<String, LibrarySyncKey> = mutableMapOf()
    private var pushJob: Job? = null

    fun snapshot(): LibraryLocalSnapshot = lock.locked {
        snapshotLocked()
    }

    fun currentTokenIfLoaded(profileId: Int): LibraryProfileToken? = lock.locked {
        if (!hasLoaded || currentProfileId != profileId) {
            null
        } else {
            tokenLocked()
        }
    }

    fun isCurrent(token: LibraryProfileToken): Boolean = lock.locked {
        isCurrentLocked(token)
    }

    fun isCurrent(snapshot: LibraryLocalSnapshot): Boolean = lock.locked {
        isCurrentLocked(snapshot)
    }

    fun isContentCurrent(snapshot: LibraryLocalSnapshot): Boolean = lock.locked {
        isContentCurrentLocked(snapshot)
    }

    fun runIfCurrent(snapshot: LibraryLocalSnapshot, block: () -> Unit): Boolean = lock.locked {
        if (!isCurrentLocked(snapshot)) {
            false
        } else {
            block()
            true
        }
    }

    fun runIfContentCurrent(snapshot: LibraryLocalSnapshot, block: () -> Unit): Boolean = lock.locked {
        if (!isContentCurrentLocked(snapshot)) {
            false
        } else {
            block()
            true
        }
    }

    fun runIfTokenCurrent(token: LibraryProfileToken, block: () -> Unit): Boolean = lock.locked {
        if (!isCurrentLocked(token)) {
            false
        } else {
            block()
            true
        }
    }

    fun beginProfileLoad(profileId: Int): LibraryStateTransition = lock.locked {
        val detachedPushJob = pushJob
        pushJob = null
        currentProfileId = profileId
        profileGeneration += 1L
        revision += 1L
        contentRevision += 1L
        hasLoaded = false
        isLoading = true
        itemsById = mutableMapOf()
        deltaCursorEventId = 0L
        deltaInitialized = false
        pendingUpsertKeysByKey = mutableMapOf()
        pendingDeleteKeysByKey = mutableMapOf()
        LibraryStateTransition(
            snapshot = snapshotLocked(),
            detachedPushJob = detachedPushJob,
        )
    }

    fun completeProfileLoad(
        token: LibraryProfileToken,
        activeProfileId: Int,
        items: Collection<LibraryItem>,
        deltaCursorEventId: Long = 0L,
        deltaInitialized: Boolean = false,
        pendingUpsertKeys: Collection<LibrarySyncKey> = emptyList(),
        pendingDeleteKeys: Collection<LibrarySyncKey> = emptyList(),
    ): LibraryLocalSnapshot? = lock.locked {
        if (activeProfileId != token.profileId || !isCurrentLocked(token)) {
            return@locked null
        }
        itemsById = items.associateByTo(mutableMapOf()) { libraryItemKey(it.id, it.type) }
        this.deltaCursorEventId = deltaCursorEventId.coerceAtLeast(0L)
        this.deltaInitialized = deltaInitialized
        pendingUpsertKeysByKey = pendingUpsertKeys
            .associateByTo(mutableMapOf()) { libraryItemKey(it.contentId, it.contentType) }
            .filterToExistingItems(itemsById)
        pendingDeleteKeysByKey = pendingDeleteKeys
            .associateByTo(mutableMapOf()) { libraryItemKey(it.contentId, it.contentType) }
            .apply { pendingUpsertKeysByKey.keys.forEach(::remove) }
        pendingDeleteKeysByKey.keys.forEach(itemsById::remove)
        hasLoaded = true
        isLoading = false
        revision += 1L
        contentRevision += 1L
        snapshotLocked()
    }

    fun reset(): LibraryStateTransition = lock.locked {
        val detachedPushJob = pushJob
        pushJob = null
        currentProfileId = 1
        profileGeneration += 1L
        revision += 1L
        contentRevision += 1L
        hasLoaded = false
        isLoading = false
        itemsById = mutableMapOf()
        deltaCursorEventId = 0L
        deltaInitialized = false
        pendingUpsertKeysByKey = mutableMapOf()
        pendingDeleteKeysByKey = mutableMapOf()
        LibraryStateTransition(
            snapshot = snapshotLocked(),
            detachedPushJob = detachedPushJob,
        )
    }

    fun markPullStarted(token: LibraryProfileToken): LibraryLocalSnapshot? = lock.locked {
        if (!isCurrentLocked(token)) return@locked null
        snapshotLocked()
    }

    fun applyServerItems(
        pullSnapshot: LibraryLocalSnapshot,
        serverItems: Collection<LibraryItem>,
        cursorEventId: Long = 0L,
    ): LibraryServerItemsApplyResult? = lock.locked {
        if (!isCurrentLocked(pullSnapshot.token)) return@locked null

        val reconciliation = reconcileLibrarySnapshot(
            serverItems = serverItems,
            localItemsByKey = itemsById,
            pendingUpsertKeys = pendingUpsertKeysByKey.keys,
            pendingDeleteKeys = pendingDeleteKeysByKey.keys,
        )
        if (itemsById != reconciliation.itemsByKey) {
            contentRevision += 1L
        }
        itemsById = reconciliation.itemsByKey
        deltaCursorEventId = cursorEventId.coerceAtLeast(0L)
        deltaInitialized = true
        hasLoaded = true
        isLoading = false
        revision += 1L
        LibraryServerItemsApplyResult(
            snapshot = snapshotLocked(),
            preservedLocalItems = reconciliation.preservedLocalItems,
        )
    }

    fun applyDeltaEvents(
        token: LibraryProfileToken,
        events: Collection<LibraryDeltaEvent>,
    ): LibraryLocalSnapshot? = lock.locked {
        if (!isCurrentLocked(token)) return@locked null

        val reconciliation = reconcileLibraryDelta(
            events = events,
            currentItemsByKey = itemsById,
            pendingUpsertKeys = pendingUpsertKeysByKey.keys,
            pendingDeleteKeys = pendingDeleteKeysByKey.keys,
            currentCursorEventId = deltaCursorEventId,
        )
        if (reconciliation.changed) {
            itemsById = reconciliation.itemsByKey
            contentRevision += 1L
        }
        deltaCursorEventId = reconciliation.cursorEventId
        deltaInitialized = true
        revision += 1L
        snapshotLocked()
    }

    fun upsert(item: LibraryItem): LibraryLocalSnapshot = lock.locked {
        val key = libraryItemKey(item.id, item.type)
        itemsById[key] = item
        pendingUpsertKeysByKey[key] = item.toLibrarySyncKey()
        pendingDeleteKeysByKey.remove(key)
        revision += 1L
        contentRevision += 1L
        snapshotLocked()
    }

    fun toggle(item: LibraryItem): LibraryLocalToggleResult = lock.locked {
        val key = libraryItemKey(item.id, item.type)
        val removedItem = itemsById.remove(key)
        val isSaved = if (removedItem != null) {
            pendingUpsertKeysByKey.remove(key)
            pendingDeleteKeysByKey[key] = removedItem.toLibrarySyncKey()
            false
        } else {
            itemsById[key] = item
            pendingUpsertKeysByKey[key] = item.toLibrarySyncKey()
            pendingDeleteKeysByKey.remove(key)
            true
        }
        revision += 1L
        contentRevision += 1L
        LibraryLocalToggleResult(
            snapshot = snapshotLocked(),
            isSaved = isSaved,
        )
    }

    fun removeById(id: String): LibraryLocalMutation = lock.locked {
        val removedEntries = itemsById
            .filterValues { item -> item.id == id }
        removedEntries.forEach { (key, item) ->
            itemsById.remove(key)
            pendingUpsertKeysByKey.remove(key)
            pendingDeleteKeysByKey[key] = item.toLibrarySyncKey()
        }
        val affectedCount = removedEntries.size
        if (affectedCount > 0) {
            revision += 1L
            contentRevision += 1L
        }
        LibraryLocalMutation(
            snapshot = snapshotLocked(),
            affectedCount = affectedCount,
        )
    }

    fun remove(id: String, type: String): LibraryLocalMutation = lock.locked {
        val key = libraryItemKey(id, type)
        val removedItem = itemsById.remove(key)
        val affectedCount = if (removedItem != null) 1 else 0
        if (removedItem != null) {
            pendingUpsertKeysByKey.remove(key)
            pendingDeleteKeysByKey[key] = removedItem.toLibrarySyncKey()
            revision += 1L
            contentRevision += 1L
        }
        LibraryLocalMutation(
            snapshot = snapshotLocked(),
            affectedCount = affectedCount,
        )
    }

    fun contains(id: String, type: String): Boolean = lock.locked {
        itemsById.containsKey(libraryItemKey(id, type))
    }

    fun keys(): Set<String> = lock.locked {
        itemsById.keys.toSet()
    }

    fun containsId(id: String): Boolean = lock.locked {
        itemsById.values.any { it.id == id }
    }

    fun findById(id: String): LibraryItem? = lock.locked {
        itemsById.values.firstOrNull { it.id == id }
    }

    fun installPushJob(
        snapshot: LibraryLocalSnapshot,
        job: Job,
    ): LibraryPushJobInstallResult = lock.locked {
        if (!isCurrentLocked(snapshot)) {
            LibraryPushJobInstallResult(installed = false, detachedPushJob = null)
        } else {
            val detachedPushJob = pushJob
            pushJob = job
            LibraryPushJobInstallResult(installed = true, detachedPushJob = detachedPushJob)
        }
    }

    fun clearPushJob(job: Job) {
        lock.locked {
            if (pushJob === job) pushJob = null
        }
    }

    fun markPushCompleted(snapshot: LibraryLocalSnapshot): LibraryLocalSnapshot? = lock.locked {
        if (!isCurrentLocked(snapshot)) {
            null
        } else {
            pendingUpsertKeysByKey.clear()
            pendingDeleteKeysByKey.clear()
            revision += 1L
            snapshotLocked()
        }
    }

    private fun tokenLocked(): LibraryProfileToken =
        LibraryProfileToken(
            profileId = currentProfileId,
            generation = profileGeneration,
        )

    private fun snapshotLocked(): LibraryLocalSnapshot =
        LibraryLocalSnapshot(
            token = tokenLocked(),
            revision = revision,
            contentRevision = contentRevision,
            hasLoaded = hasLoaded,
            isLoading = isLoading,
            items = itemsById.values.toList(),
            deltaCursorEventId = deltaCursorEventId,
            deltaInitialized = deltaInitialized,
            pendingUpsertKeys = pendingUpsertKeysByKey.values.toList(),
            pendingDeleteKeys = pendingDeleteKeysByKey.values.toList(),
        )

    private fun isCurrentLocked(token: LibraryProfileToken): Boolean =
        currentProfileId == token.profileId && profileGeneration == token.generation

    private fun isCurrentLocked(snapshot: LibraryLocalSnapshot): Boolean =
        isCurrentLocked(snapshot.token) && revision == snapshot.revision

    private fun isContentCurrentLocked(snapshot: LibraryLocalSnapshot): Boolean =
        isCurrentLocked(snapshot.token) && contentRevision == snapshot.contentRevision
}

private fun MutableMap<String, LibrarySyncKey>.filterToExistingItems(
    itemsById: Map<String, LibraryItem>,
): MutableMap<String, LibrarySyncKey> =
    apply {
        keys.retainAll(itemsById.keys)
    }

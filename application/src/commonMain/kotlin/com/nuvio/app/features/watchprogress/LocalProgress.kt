package com.nuvio.app.features.watchprogress

class LocalProgress(private val lock: TransitionLock) {
    fun isDirty(key: String) = lock.locked { key in dirtyProgressKeys }

    fun acknowledgeKeys(keys: Collection<String>) {
        lock.locked { dirtyProgressKeys.removeAll(keys.toSet()) }
    }

    private var entriesByProgressKey: MutableMap<String, WatchProgressEntry> = mutableMapOf()
    private var dirtyProgressKeys: MutableSet<String> = mutableSetOf()

    fun acknowledgeCurrentProfilePush(entries: Collection<WatchProgressEntry>): Boolean =
        lock.locked {
            var changed = false
            entries.forEach { pushed ->
                val key = pushed.resolvedProgressKey()
                val current = entriesByProgressKey[key]
                if (
                    (current == null || current.lastUpdatedEpochMs <= pushed.lastUpdatedEpochMs) &&
                    dirtyProgressKeys.remove(key)
                ) {
                    changed = true
                }
            }
            changed
        }

    fun removeStoredLocalEntries(entries: Collection<WatchProgressEntry>): List<WatchProgressEntry> =
        lock.locked {
            val targetKeys = entries.mapTo(mutableSetOf()) { entry -> entry.resolvedProgressKey() }
            val keysToRemove = entriesByProgressKey
                .filterValues { localEntry ->
                    localEntry.resolvedProgressKey() in targetKeys || entries.any { target ->
                        localEntry.parentMetaId == target.parentMetaId &&
                            localEntry.seasonNumber == target.seasonNumber &&
                            localEntry.episodeNumber == target.episodeNumber
                    }
                }
                .keys
                .toList()
            dirtyProgressKeys.removeAll(keysToRemove.toSet())
            keysToRemove.mapNotNull(entriesByProgressKey::remove)
        }

    fun localEntriesSnapshot(): List<WatchProgressEntry> =
        lock.locked {
            entriesByProgressKey.values.toList()
        }

    fun localEntry(progressKey: String): WatchProgressEntry? =
        lock.locked {
            entriesByProgressKey[progressKey]
        }

    fun localEntryCount(): Int =
        lock.locked {
            entriesByProgressKey.size
        }

    fun clearLocalEntries() {
        lock.locked {
            entriesByProgressKey.clear()
            dirtyProgressKeys.clear()
        }
    }

    fun dirtyProgressKeysSnapshot(): Set<String> =
        lock.locked {
            dirtyProgressKeys.toSet()
        }

    fun replaceDirtyProgressKeys(keys: Collection<String>) {
        lock.locked {
            dirtyProgressKeys = keys
                .filterTo(mutableSetOf()) { key -> key in entriesByProgressKey }
        }
    }

    fun markProgressDirty(entry: WatchProgressEntry) {
        lock.locked {
            dirtyProgressKeys += entry.resolvedProgressKey()
        }
    }

    fun clearProgressDirty(progressKey: String) {
        lock.locked {
            dirtyProgressKeys -= progressKey
        }
    }

    fun migrateDirtyProgressKeys(migrations: Map<String, String>) {
        if (migrations.isEmpty()) return
        lock.locked {
            migrations.forEach { (oldKey, newKey) ->
                if (dirtyProgressKeys.remove(oldKey)) {
                    dirtyProgressKeys += newKey
                }
            }
        }
    }

    fun replaceLocalEntries(entries: Collection<WatchProgressEntry>) {
        lock.locked {
            entriesByProgressKey = entries.newestByProgressKey().toMutableMap()
        }
    }

    fun replaceLocalEntries(entries: Map<String, WatchProgressEntry>) {
        lock.locked {
            entriesByProgressKey = entries.values.newestByProgressKey().toMutableMap()
        }
    }

    fun upsertLocalEntry(entry: WatchProgressEntry) {
        lock.locked {
            val resolvedEntry = entry.withResolvedProgressKey()
            entriesByProgressKey[resolvedEntry.resolvedProgressKey()] = resolvedEntry
        }
    }

    fun removeLocalEntry(progressKey: String): WatchProgressEntry? =
        lock.locked {
            dirtyProgressKeys -= progressKey
            entriesByProgressKey.remove(progressKey)
        }

    fun removeLocalEntriesForVideoIds(
        videoIds: Collection<String>,
        parentMetaId: String?,
    ): List<WatchProgressEntry> =
        lock.locked {
            if (videoIds.isEmpty()) return@locked emptyList()
            val ids = videoIds.toSet()
            val keysToRemove = entriesByProgressKey
                .filterValues { entry ->
                    entry.videoId in ids &&
                        (parentMetaId == null || entry.parentMetaId == parentMetaId)
                }
                .keys
                .toList()
            dirtyProgressKeys.removeAll(keysToRemove.toSet())
            keysToRemove.mapNotNull(entriesByProgressKey::remove)
        }
}

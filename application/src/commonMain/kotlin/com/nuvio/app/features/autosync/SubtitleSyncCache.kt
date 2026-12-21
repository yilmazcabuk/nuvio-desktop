package com.nuvio.app.features.autosync

/** Small access-ordered LRU map. Not thread-safe: callers hold their own lock. */
class AutoSyncLruCache<K, V>(private val maxEntries: Int) {
    private val map = LinkedHashMap<K, V>()

    operator fun get(key: K): V? {
        val value = map.remove(key) ?: return null
        map[key] = value
        return value
    }

    operator fun set(key: K, value: V) {
        map.remove(key)
        map[key] = value
        while (map.size > maxEntries) {
            map.remove(map.keys.first())
        }
    }

    fun remove(key: K): V? = map.remove(key)
}

/** `MutableMap.putIfAbsent` for common code: returns the previous value, or null after inserting. */
fun <K, V> MutableMap<K, V>.autoSyncPutIfAbsent(key: K, value: V): V? {
    val existing = this[key]
    if (existing == null) this[key] = value
    return existing
}

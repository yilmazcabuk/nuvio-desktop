package com.nuvio.app.features.simkl

/** Each vector is ordered by media type, then activity within that type. */
data class SimklCatalogVersions(
    val items: List<String?>,
    val removals: List<String?>,
    val playback: List<String?>,
)

class SimklCatalogEntries<E>(
    private val stableKey: (E) -> String?,
    private val order: Comparator<E>,
) {
    fun initial(entries: List<E>): List<E> = entries.distinctBy(stableKey)

    fun merge(current: List<E>, delta: List<E>): List<E> {
        val byKey = linkedMapOf<String, E>()
        current.forEach { entry -> stableKey(entry)?.let { byKey[it] = entry } }
        delta.forEach { entry -> stableKey(entry)?.let { byKey[it] = entry } }
        return byKey.values.sortedWith(order)
    }

    fun retain(current: List<E>, authoritative: List<E>): List<E> {
        val allowed = authoritative.mapNotNullTo(mutableSetOf(), stableKey)
        return current.filter { stableKey(it) in allowed }.sortedWith(order)
    }
}

package com.nuvio.app.features.collection

/** Editing preserves the first position of an ID and applies profile settings to incoming rows. */
class EditCollections<T : CollectionDefinition>(
    private val load: () -> List<T>,
    private val applySettings: (T) -> T,
    private val save: (List<T>) -> Unit,
) {
    fun add(collection: T) {
        save(load().upsertCollectionById(applySettings(collection)))
    }

    fun update(collection: T) {
        val current = load().deduplicatedById()
        val updated = applySettings(collection)
        save(current.map { if (it.id == collection.id) updated else it })
    }

    fun remove(id: String) {
        save(load().filterNot { it.id == id })
    }

    fun move(fromIndex: Int, toIndex: Int) {
        val list = load()
        if (fromIndex == toIndex || fromIndex !in list.indices || toIndex !in list.indices) return
        val reordered = list.toMutableList()
        reordered.add(toIndex, reordered.removeAt(fromIndex))
        save(reordered)
    }
}

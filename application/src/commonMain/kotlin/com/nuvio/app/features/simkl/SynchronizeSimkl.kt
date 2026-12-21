package com.nuvio.app.features.simkl

data class SimklCatalogState<E, P, A>(
    val initialized: Boolean,
    val watermark: String?,
    val activities: A?,
    val entries: List<E>,
    val playback: List<P>,
    val syncedAt: Long?,
    val checkedAt: Long?,
    val schemaVersion: Int = 1,
)

interface SimklCatalogSource<E, P, A> {
    suspend fun activities(): A
    fun watermark(activities: A): String?
    fun versions(activities: A): SimklCatalogVersions
    suspend fun initialEntries(): List<E>
    suspend fun changes(since: String): List<E>
    suspend fun currentIds(): List<E>
    suspend fun playback(): List<P>
    fun mergePlayback(fetched: List<P>, held: List<P>): List<P>
}

/** Only an authoritative ID list can remove an entry. Changes alone are partial. */
class SynchronizeSimkl<E, P, A : Any>(
    private val source: SimklCatalogSource<E, P, A>,
    private val catalog: SimklCatalogEntries<E>,
    private val now: () -> Long,
    private val reconcile: (SimklCatalogState<E, P, A>) -> SimklCatalogState<E, P, A>,
) {
    suspend fun synchronize(current: SimklCatalogState<E, P, A>): SimklCatalogState<E, P, A> {
        if (!current.initialized) return initialSync()
        val activities = source.activities()
        val watermark = source.watermark(activities)
        if (watermark == current.watermark) {
            return current.copy(activities = activities, checkedAt = now())
        }
        val since = current.watermark ?: return initialSync()
        val before = current.activities?.let(source::versions)
        val after = source.versions(activities)
        var entries = current.entries
        if (before?.items != after.items) entries = catalog.merge(entries, source.changes(since))
        if (before?.removals != after.removals) entries = catalog.retain(entries, source.currentIds())
        val playback = if (before?.playback != after.playback) {
            source.mergePlayback(source.playback(), current.playback)
        } else current.playback
        val time = now()
        return reconcile(SimklCatalogState(true, watermark, activities, entries, playback, time, time, current.schemaVersion))
    }

    private suspend fun initialSync(): SimklCatalogState<E, P, A> {
        val entries = catalog.initial(source.initialEntries())
        val playback = source.playback()
        val activities = source.activities()
        val time = now()
        return reconcile(SimklCatalogState(true, source.watermark(activities), activities, entries, playback, time, time))
    }
}

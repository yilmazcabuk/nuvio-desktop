package com.nuvio.app.features.mdblist

import com.nuvio.app.features.tracking.TrackingMediaKind
import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.trakt.EpisodeMappingEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Remaps episodes between the addon's numbering and MDBList's, which follows TMDB.
 *
 * Anime is often split into seasons differently on TMDB and in the metadata an addon serves, so
 * TMDB S1E35 can be S2E11 for the addon. When the two sides have different seasons, episodes are
 * matched by title and otherwise by their position in the whole episode list, the same way Trakt
 * numbering is remapped. Shows with the same seasons keep their numbers, so a few merged
 * two-parters do not shift every later season.
 */
class MdbListEpisodeMappingService(
    private val coroutineScope: CoroutineScope,
    private val addonEpisodes: suspend (contentId: String) -> List<EpisodeMappingEntry>,
    private val tmdb: MdbListTmdbEpisodes,
    private val warning: (String) -> Unit = {},
    private val debug: (String) -> Unit = {},
) {
    private val mutableResolved = MutableStateFlow<Map<String, MdbListEpisodeMapping>>(emptyMap())
    private val mutableRemapped = MutableStateFlow<Map<String, MdbListEpisodeMapping>>(emptyMap())
    private val prefetched = MutableStateFlow<Set<String>>(emptySet())
    private val inFlightMutex = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<MdbListEpisodeMapping?>>()

    val remapped: StateFlow<Map<String, MdbListEpisodeMapping>> = mutableRemapped.asStateFlow()

    /** The mapping for [contentId] when it was already resolved, without touching the network. */
    fun cached(contentId: String): MdbListEpisodeMapping? = mutableResolved.value[contentId.trim()]

    /**
     * Resolves the mapping for the show the addon serves as [contentId], using the TMDB id MDBList
     * reported when [projection] has one. Returns null when either side's episodes could not be
     * loaded, so the caller keeps the numbering it has.
     */
    suspend fun resolve(contentId: String, projection: MdbListProgressProjection): MdbListEpisodeMapping? {
        val key = contentId.trim().takeIf(String::isNotBlank) ?: return null
        cached(key)?.let { return remember(key, it, projection) }
        val (deferred, owner) = inFlightMutex.withLock {
            cached(key)?.let { return remember(key, it, projection) }
            inFlight[key]?.let { it to false }
                ?: CompletableDeferred<MdbListEpisodeMapping?>().also { inFlight[key] = it }.let { it to true }
        }
        if (!owner) return deferred.await()
        return try {
            load(key, projection.tmdbShowId(key)).also { mapping ->
                if (mapping != null) remember(key, mapping, projection)
                deferred.complete(mapping)
            }
        } catch (error: CancellationException) {
            deferred.complete(null)
            throw error
        } catch (error: Exception) {
            warning("episode mapping failed for $key: ${error.message}")
            deferred.complete(null)
            null
        } finally {
            withContext(NonCancellable) { inFlightMutex.withLock { inFlight.remove(key) } }
        }
    }

    /** Resolves in the background the shows in [contentIds] that were not tried yet. */
    fun prefetch(contentIds: Collection<String>, projection: MdbListProgressProjection) {
        val pending = contentIds.filterTo(linkedSetOf()) { it !in mutableResolved.value && it !in prefetched.value }
        if (pending.isEmpty()) return
        prefetched.update { it + pending }
        coroutineScope.launch { pending.forEach { resolve(it, projection) } }
    }

    /**
     * [reference] with its episode moved from the addon's numbering to TMDB's, which MDBList reads
     * season and episode numbers in. References that need no remapping come back unchanged.
     */
    suspend fun toMdbListNumbering(
        reference: TrackingMediaReference,
        projection: MdbListProgressProjection,
    ): TrackingMediaReference {
        if (reference.kind == TrackingMediaKind.MOVIE) return reference
        val episode = reference.episode ?: return reference
        val season = episode.season ?: return reference
        val catalog = reference.catalog ?: return reference
        val tmdb = resolve(catalog.contentId, projection)
            ?.toTmdb(season, episode.number, catalog.videoId) ?: return reference
        if (tmdb.season == season && tmdb.episode == episode.number) return reference
        return reference.copy(episode = episode.copy(season = tmdb.season, number = tmdb.episode))
    }

    /**
     * Keeps [mapping] under every id MDBList knows the show by, so records that name it by another
     * id find it too. Ids MDBList learns later are added the next time the show is resolved.
     */
    private fun remember(
        contentId: String,
        mapping: MdbListEpisodeMapping,
        projection: MdbListProgressProjection,
    ): MdbListEpisodeMapping {
        val ids = projection.showIdSiblings[contentId].orEmpty() + contentId
        if (ids.any { mutableResolved.value[it] !== mapping }) {
            val added = ids.associateWith { mapping }
            mutableResolved.update { current -> current + added }
            if (mapping.remaps) mutableRemapped.update { current -> current + added }
        }
        return mapping
    }

    fun clear() {
        mutableResolved.value = emptyMap()
        mutableRemapped.value = emptyMap()
        prefetched.value = emptySet()
    }

    private suspend fun load(contentId: String, tmdbShowId: Long?): MdbListEpisodeMapping? {
        val addon = addonEpisodes(contentId)
        if (addon.isEmpty()) return null
        val tmdbId = tmdbShowId ?: tmdb.showId(contentId) ?: return null
        val seasons = tmdb.seasonCounts(tmdbId)
        if (seasons.isEmpty()) return null
        if (seasons.keys == addon.mapTo(mutableSetOf(), EpisodeMappingEntry::season)) return MdbListEpisodeMapping.Unchanged

        val tmdbEpisodes = coroutineScope {
            val semaphore = Semaphore(TMDB_SEASON_REQUEST_CONCURRENCY)
            seasons.keys.sorted().map { season ->
                async { semaphore.withPermit { tmdb.episodes(tmdbId, season) } }
            }.awaitAll().flatten()
        }
        if (tmdbEpisodes.isEmpty()) return null
        debug("remapping $contentId: addon=${addon.seasonCounts()} tmdb=${tmdbEpisodes.seasonCounts()}")
        return MdbListEpisodeMapping.between(addon, tmdbEpisodes)
    }

    private fun List<EpisodeMappingEntry>.seasonCounts(): Map<Int, Int> =
        groupBy { it.season }.mapValues { it.value.size }

    private companion object {
        const val TMDB_SEASON_REQUEST_CONCURRENCY = 4
    }
}

/** TMDB's episode list for a show, as MDBList numbers it. */
interface MdbListTmdbEpisodes {
    suspend fun showId(contentId: String): Long?
    suspend fun seasonCounts(showId: Long): Map<Int, Int>
    suspend fun episodes(showId: Long, season: Int): List<EpisodeMappingEntry>
}

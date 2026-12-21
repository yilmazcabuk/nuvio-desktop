package com.nuvio.app.features.servers

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.watched.WatchedItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class UpdateServerWatched(
    private val scope: CoroutineScope,
    private val servers: ServerAccess,
    private val enabled: () -> List<ServerConnection>,
    private val connection: (String) -> ServerConnection?,
    private val matcher: () -> MatchServerTitles,
    private val mark: (Collection<WatchedItem>) -> Unit,
    private val unmark: (Collection<WatchedItem>) -> Unit,
    private val clearFullyWatched: (String, String) -> Unit,
    private val detailsFor: suspend (ServerItemRef) -> ServerItemDetails,
    private val importWatchState: (ServerItemDetails) -> Unit,
    private val reconcile: (MetaDetails) -> Unit,
    private val reportFailure: suspend () -> Unit,
    private val info: (String) -> Unit,
    private val warn: (Throwable?, String) -> Unit,
) {
    fun isServerItem(item: WatchedItem): Boolean = ServerItemRef.isServerId(item.id)

    suspend fun apply(items: Collection<WatchedItem>, played: Boolean) {
        val targets = targets(items)
        val failed = write(targets, played)
        if (failed.isEmpty()) {
            if (targets.isNotEmpty()) info("Marked ${targets.size} server items played=$played")
            return
        }
        warn(null, "Could not mark ${failed.size} of ${targets.size} server items played=$played")
        reportFailure()
        if (played) {
            val series = failed.filter { it.episode != null }.distinctBy { it.id }
            unmark(
                failed + items.filter { item -> item.episode == null && series.any { it.id == item.id } },
            )
            series.forEach { clearFullyWatched(it.id, it.type) }
        } else {
            mark(failed)
        }
        failed.mapNotNull { ServerItemRef.parse(it.id) }.distinct().forEach { resync(it) }
    }

    fun mirror(items: Collection<WatchedItem>, played: Boolean): Job? {
        val connections = enabled().filter { it.useCatalogMetadata }
        if (connections.isEmpty() || items.none { !isServerItem(it) }) return null
        return scope.launch {
            var lookupFailures = 0
            val targets = items.filterNot(::isServerItem).flatMap { item ->
                val request = matcher().request(item.type, item.videoId ?: item.id, item.season, item.episode)
                    ?: return@flatMap emptyList()
                connections.filter { matcher().supports(it, request.kind) }.flatMap { connection ->
                    try {
                        matcher().match(connection, request, forceRefresh = false)
                            .also { if (it.isEmpty()) info("No ${connection.providerId} match for ${item.label()}") }
                            .map { it to item }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        lookupFailures++
                        warn(error, "Looking up ${item.label()} on ${connection.providerId} failed")
                        emptyList()
                    }
                }
            }.distinctBy { it.first }
            if (lookupFailures > 0) {
                warn(null, "Skipped mirroring played=$played after $lookupFailures failed lookups")
                reportFailure()
                return@launch
            }
            val failed = write(targets, played)
            if (failed.isNotEmpty()) {
                warn(null, "Could not mirror played=$played to ${failed.size} of ${targets.size} server items")
                reportFailure()
                return@launch
            }
            info("Mirrored played=$played to ${targets.size} server items")
        }
    }

    fun targets(items: Collection<WatchedItem>): List<Pair<ServerItemRef, WatchedItem>> =
        items.mapNotNull { item -> item.serverRef()?.let { it to item } }.distinctBy { it.first }

    suspend fun write(targets: List<Pair<ServerItemRef, WatchedItem>>, played: Boolean): List<WatchedItem> {
        val failed = mutableListOf<WatchedItem>()
        targets.chunked(WRITE_BATCH).forEach { batch ->
            if (failed.isNotEmpty()) {
                failed += batch.map { it.second }
                return@forEach
            }
            failed += coroutineScope {
                batch.map { (ref, item) -> async { item.takeUnless { setPlayed(ref, played) } } }.awaitAll().filterNotNull()
            }
        }
        return failed
    }

    private fun WatchedItem.serverRef(): ServerItemRef? = when {
        episode != null -> ServerItemRef.parse(videoId)
        type == ServerMediaKind.MOVIE.contentType -> ServerItemRef.parse(id)
        else -> null
    }

    private suspend fun setPlayed(ref: ServerItemRef, played: Boolean): Boolean =
        try {
            servers.call(ref.connectionId) { provider, session ->
                if (!provider.supports(ServerCapability.USER_STATE_WRITE)) throw ServerException(ServerFailure.UNSUPPORTED)
                provider.setPlayed(session, ref.itemId, played)
            }
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            warn(error, "Setting played=$played on ${ref.label()} failed")
            false
        }

    private suspend fun resync(ref: ServerItemRef) {
        val details = try {
            detailsFor(ref)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            warn(error, "Refreshing ${ref.label()} after a failed write failed")
            return
        }
        importWatchState(details)
        reconcile(details.meta)
    }

    private fun ServerItemRef.label(): String = "${connection(connectionId)?.providerId ?: connectionId} item $itemId"

    private fun WatchedItem.label(): String = "$type ${videoId ?: id}"

    private companion object {
        const val WRITE_BATCH = 6
    }
}

package com.nuvio.app.features.servers

import com.nuvio.app.core.sync.TransitionLock
import kotlinx.coroutines.CancellationException

/**
 * Server types the account backend has refused. One refused entry fails the whole upload, so these are left out for a
 * while and the other servers keep syncing; they join in by themselves once the backend accepts them.
 */
class RefusedServerTypes(private val lock: TransitionLock, private val now: () -> Long) {
    private val refusedAt = mutableMapOf<String, Long>()

    fun isRefused(providerId: String): Boolean = lock.locked {
        val at = refusedAt[providerId]
        when {
            at == null -> false
            now() - at < RETRY_AFTER_MS -> true
            else -> {
                refusedAt.remove(providerId)
                false
            }
        }
    }

    /** Sends [snapshot] without any refused type and returns what the backend accepted. */
    suspend fun upload(snapshot: ServerSyncSnapshot, send: suspend (ServerSyncSnapshot) -> Unit): ServerSyncSnapshot {
        var allowed = accepted(snapshot)
        while (true) {
            try {
                send(allowed)
                return allowed
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val provider = refusedProvider(error)?.takeIf { id -> allowed.servers.any { it.providerId == id } }
                    ?: throw error
                lock.locked { refusedAt[provider] = now() }
                allowed = accepted(allowed)
            }
        }
    }

    private fun accepted(snapshot: ServerSyncSnapshot) = ServerSyncSnapshot(
        profileId = snapshot.profileId,
        version = snapshot.version,
        servers = snapshot.servers.filterNot { isRefused(it.providerId) },
        pendingPush = snapshot.pendingPush,
        syncedKeys = snapshot.syncedKeys,
    )

    private fun refusedProvider(error: Throwable): String? =
        generateSequence(error) { it.cause }
            .firstNotNullOfOrNull { failure -> failure.message?.let(REFUSED_PROVIDER::find)?.groupValues?.get(1) }

    private companion object {
        const val RETRY_AFTER_MS = 24 * 60 * 60_000L
        val REFUSED_PROVIDER = Regex("Unsupported media server provider: ([A-Za-z0-9_-]+)")
    }
}

class SyncMediaServers(
    private val canSync: (Int) -> Boolean,
    private val snapshot: (Int) -> ServerSyncSnapshot?,
    private val apply: (ServerSyncSnapshot, List<SyncedServer>, Set<String>) -> Boolean,
    private val pull: suspend (Int) -> List<SyncedServer>?,
    private val push: suspend (ServerSyncSnapshot) -> Unit,
    private val refusedTypes: RefusedServerTypes,
) {
    suspend operator fun invoke(profileId: Int, pushOnly: Boolean): Boolean {
        if (!canSync(profileId)) return false
        val local = snapshot(profileId) ?: return false
        if (local.syncedKeys != null && (pushOnly || local.pendingPush)) {
            if (local.pendingPush) push(local)
            return false
        }
        val remote = pull(profileId)
        if (!canSync(profileId)) return false
        if (remote == null) {
            if (local.servers.isNotEmpty() || local.pendingPush) push(local)
            return false
        }
        val merged = mergeSyncedServers(local.servers, remote, local.syncedKeys)
        val remoteKeys = remote.mapTo(mutableSetOf()) { it.key }
        if (!apply(local, merged, remoteKeys)) return false
        if (merged.any { it.key !in remoteKeys && !refusedTypes.isRefused(it.providerId) }) {
            snapshot(profileId)?.let { push(it) }
        }
        return merged != local.servers
    }
}

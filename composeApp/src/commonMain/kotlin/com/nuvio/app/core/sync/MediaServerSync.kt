package com.nuvio.app.core.sync

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.servers.RefusedServerTypes
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerSyncSnapshot
import com.nuvio.app.features.servers.SyncedServer
import com.nuvio.app.features.servers.SyncedServerWire
import com.nuvio.app.features.servers.SyncMediaServers
import com.nuvio.app.features.servers.toSyncPayload
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.TimeSource

private const val MEDIA_SERVER_PUSH_DEBOUNCE_MS = 500L

@Serializable
private data class SupabaseMediaServers(
    @SerialName("servers_json") val servers: List<SyncedServerWire> = emptyList(),
)

object MediaServerSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("MediaServerSync")
    private val syncMutex = Mutex()
    private var observeJob: Job? = null
    private val clockStart = TimeSource.Monotonic.markNow()
    private val refusedTypes = RefusedServerTypes(LocalTransitionLock()) { clockStart.elapsedNow().inWholeMilliseconds }
    private val sync = SyncMediaServers(
        canSync = ::canSync,
        snapshot = ServerRepository::syncSnapshot,
        apply = ServerRepository::applySync,
        pull = ::pull,
        push = ::push,
        refusedTypes = refusedTypes,
    )

    @OptIn(FlowPreview::class)
    fun startObserving() {
        if (observeJob?.isActive == true) return
        observeJob = scope.launch {
            ServerRepository.localChanges
                .debounce(MEDIA_SERVER_PUSH_DEBOUNCE_MS)
                .collect { profileId ->
                    try {
                        syncMutex.withLock { sync(profileId, pushOnly = true) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        AuthRepository.signOutIfSessionInvalid(error, "Media server push")
                        log.e(error) { "Failed to push media servers for profile $profileId" }
                    }
                }
        }
    }

    fun clearAccountState() {
        observeJob?.cancel()
        observeJob = null
    }

    suspend fun syncFromRemote(profileId: Int): Boolean = syncMutex.withLock {
        try {
            sync(profileId, pushOnly = false)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            AuthRepository.signOutIfSessionInvalid(error, "Media server sync")
            log.e(error) { "Media server sync failed for profile $profileId" }
            throw error
        }
    }

    private suspend fun pull(profileId: Int): List<SyncedServer>? {
        val params = buildJsonObject { put("p_profile_id", profileId) }
        return SupabaseProvider.client.postgrest
            .rpc("sync_pull_media_servers", params)
            .decodeList<SupabaseMediaServers>()
            .firstOrNull()
            ?.servers?.map(SyncedServerWire::restore)
    }

    private suspend fun push(snapshot: ServerSyncSnapshot) {
        val uploaded = refusedTypes.upload(snapshot) { allowed ->
            SupabaseProvider.client.postgrest.rpc(
                function = "sync_push_media_servers",
                parameters = buildJsonObject {
                    put("p_profile_id", allowed.profileId)
                    put("p_servers", allowed.servers.toSyncPayload())
                    putSyncOriginClientId()
                },
            )
        }
        ServerRepository.markPushed(uploaded)
        if (uploaded.servers.size < snapshot.servers.size) {
            log.i { "Backend refused ${snapshot.servers.size - uploaded.servers.size} media servers; keeping them on this device" }
        }
        log.d { "Pushed ${uploaded.servers.size} media servers for profile ${uploaded.profileId}" }
    }

    private fun canSync(profileId: Int): Boolean {
        if (NuvioApi.isActive) return false
        val state = AuthRepository.state.value as? AuthState.Authenticated ?: return false
        return !state.isAnonymous && ProfileRepository.activeProfileId == profileId
    }
}

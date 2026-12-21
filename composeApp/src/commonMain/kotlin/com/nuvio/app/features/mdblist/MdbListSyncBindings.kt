package com.nuvio.app.features.mdblist

import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

private fun MdbListAuthState.syncAccount() = MdbListSyncAccount(scope, isAuthenticated, user?.id)

fun MdbListSyncRepository(
    storage: MdbListSyncStorage,
    auth: MdbListAuthStore,
    api: MdbListApiClient,
    activeProfileId: StateFlow<Int>,
    coroutineScope: CoroutineScope,
    now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    ratingsEnabled: () -> Boolean = {
        TrackingSettingsRepository.uiState.value.ratingSource == TrackingProviderId.MDBLIST
    },
    remote: (MdbListAuthScope) -> MdbListSyncRemote = { MdbListHttpSyncRemote(api, it) }
): MdbListSyncRepository = MdbListSyncRepository(
    storage = object : MdbListSnapshots {
        override suspend fun load(profileId: Int) = storage.load(profileId)?.let { payload ->
            runCatching { MdbListSnapshotCodec.decode(payload) }.getOrNull()
        }

        override suspend fun save(profileId: Int, snapshot: MdbListSyncSnapshot, checkScope: () -> Unit) {
            storage.save(profileId, MdbListSnapshotCodec.encode(snapshot), checkScope)
        }

        override suspend fun remove(profileId: Int, checkScope: () -> Unit) {
            storage.remove(profileId, checkScope)
        }
    },
    account = { auth.state.value.syncAccount() },
    accountChanges = auth.state.map { it.syncAccount() },
    isCurrent = auth::isCurrent,
    refreshAccount = { api.refreshUser(it) },
    activeProfileId = activeProfileId,
    coroutineScope = coroutineScope,
    now = now,
    dispatcher = dispatcher,
    ratingsEnabled = ratingsEnabled,
    remote = remote,
    classify = Throwable::toMdbListSyncError,
    retryAt = { (it as? MdbListApiException)?.retryAtEpochMs },
)

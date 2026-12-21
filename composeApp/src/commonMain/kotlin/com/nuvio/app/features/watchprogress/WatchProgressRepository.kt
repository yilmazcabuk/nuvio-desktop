package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.sync.LocalTransitionLock
import com.nuvio.app.features.watching.sync.HistoryPull
import com.nuvio.app.features.watching.sync.pullHistory
import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.tracking.ensureTrackingProvidersRegistered
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.AddonsUiState
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.profiles.ProfilePreload
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.tracking.TrackingProgressProvider
import com.nuvio.app.features.tracking.TrackingProgressSnapshot
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.tracking.effectiveWatchProgressSource
import com.nuvio.app.features.tracking.providerId
import com.nuvio.app.features.watching.application.WatchingActions
import com.nuvio.app.features.watching.sync.ProgressSyncAdapter
import com.nuvio.app.features.watching.sync.SupabaseProgressSyncAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Snapshot of the state a persist will write. It is kept in memory until the background
 * write lands so a reload never observes an older file than the state we already have.
 */
private data class PendingWatchProgressPayload(
    val sequence: Long = 0L,
    val entries: List<WatchProgressEntry>,
    val lastSuccessfulPushEpochMs: Long,
    val deltaCursorEventId: Long,
    val deltaInitialized: Boolean,
    val dirtyProgressKeys: Set<String>,
)

private data class MetadataProviderReadiness(
    val providers: List<AddonManifest>,
) {
    val fingerprint: String
        get() = providers.map(AddonManifest::transportUrl).sorted().joinToString(separator = "|")

    val isReady: Boolean
        get() = providers.isNotEmpty()
}

object WatchProgressRepository {
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val accountScopeLock = SynchronizedObject()
    private var accountScopeJob: Job = SupervisorJob()
    private var accountScope = CoroutineScope(accountScopeJob + Dispatchers.Default)
    private val log = Logger.withTag("WatchProgressRepository")

    private val _uiState = MutableStateFlow(WatchProgressUiState())
    val uiState: StateFlow<WatchProgressUiState> = _uiState.asStateFlow()

    private var hasLoaded = false
    private var hasLoadedNuvioRemoteProgress = false
    private var currentProfileId: Int = 1
    private var profileGeneration: Long = 0L
    private var activeSource: WatchProgressSource = WatchProgressSource.NUVIO_SYNC
    private val _activeSourceState = MutableStateFlow(activeSource)
    internal val activeSourceState: StateFlow<WatchProgressSource> = _activeSourceState.asStateFlow()
    private val local = LocalProgress(LocalTransitionLock())
    private var metadataResolutionJob: Job? = null
    private val metadataResolutionRetryCoordinator = MetadataResolutionRetryCoordinator(LocalTransitionLock())
    private val enrichment = ResolveProgressMetadata(
        lock = LocalTransitionLock(),
        fetch = { key -> MetaDetailsRepository.fetch(key.metaType, key.metaId) },
    )

    private val persistLock = SynchronizedObject()
    private var persistSequence = 0L
    private var persistedSequence = 0L
    private val pendingPersists = mutableMapOf<Int, PendingWatchProgressPayload>()
    private val payloadPreload = ProfilePreload<StoredWatchProgressPayload>()
    private val providerMetadataOverlay = ProviderProgressMetadataOverlay(LocalTransitionLock())
    private val nuvioPullMutex = Mutex()
    private var lastSuccessfulPushEpochMs = 0L
    private var deltaCursorEventId = 0L
    private var deltaInitialized = false
    private val remoteWriteDeduplicator = RemoteProgressWriteDeduplicator(LocalTransitionLock())
    internal var syncAdapter: ProgressSyncAdapter = SupabaseProgressSyncAdapter

    init {
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.progressProviders().forEach { provider ->
            syncScope.launch {
                provider.changes.collectLatest {
                    if (activeSource.providerId == provider.providerId) {
                        publish()
                        if (hasLoaded && !provider.providesCompleteMetadata) {
                            resolveRemoteMetadata()
                        }
                    }
                }
            }
        }

        syncScope.launch {
            AddonRepository.uiState.collectLatest { state ->
                retryMetadataResolutionWhenAddonMetaProvidersReady(state)
            }
        }

    }

    fun ensureLoaded() {
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.ensureLoaded()
        TrackingSettingsRepository.ensureLoaded()
        TrackingProviderRegistry.progressProviders().forEach(TrackingProgressProvider::ensureLoaded)
        if (!hasLoaded) {
            updateActiveSource(
                effectiveWatchProgressSource(
                    requestedSource = TrackingSettingsRepository.uiState.value.watchProgressSource,
                    isProviderAuthenticated = ::isProgressProviderAvailable,
                ),
            )
            loadFromDisk(ProfileRepository.activeProfileId)
        }
    }

    suspend fun preload(profileId: Int) {
        if (synchronized(persistLock) { pendingPersists[profileId] } != null) return
        val payload = withContext(Dispatchers.Default) { readStoredPayload(profileId) } ?: return
        payloadPreload.put(profileId, payload)
    }

    fun onProfileChanged(profileId: Int) {
        val preloaded = payloadPreload.take(profileId)
        if (profileId == currentProfileId && hasLoaded) return
        updateActiveSource(
            effectiveWatchProgressSource(
                requestedSource = TrackingSettingsRepository.uiState.value.watchProgressSource,
                isProviderAuthenticated = ::isProgressProviderAvailable,
            ),
        )
        loadFromDisk(profileId, preloaded)
        TrackingProviderRegistry.progressProviders().forEach(TrackingProgressProvider::onProfileChanged)
    }

    fun clearLocalState() {
        val previousAccountJob = synchronized(accountScopeLock) {
            accountScopeJob.also {
                accountScopeJob = SupervisorJob()
                accountScope = CoroutineScope(accountScopeJob + Dispatchers.Default)
            }
        }
        previousAccountJob.cancel()
        cancelMetadataResolution(resetProviderHistory = true)
        hasLoaded = false
        hasLoadedNuvioRemoteProgress = false
        currentProfileId = 1
        profileGeneration += 1L
        updateActiveSource(WatchProgressSource.NUVIO_SYNC)
        providerMetadataOverlay.clear()
        local.clearLocalEntries()
        enrichment.clear()
        lastSuccessfulPushEpochMs = 0L
        deltaCursorEventId = 0L
        deltaInitialized = false
        remoteWriteDeduplicator.clear()
        TrackingProviderRegistry.progressProviders().forEach(TrackingProgressProvider::clearLocalState)
        _uiState.value = WatchProgressUiState()
    }

    private fun readStoredPayload(profileId: Int): StoredWatchProgressPayload? =
        WatchProgressStorage.loadPayload(profileId).orEmpty().trim()
            .takeIf { it.isNotEmpty() }
            ?.let(WatchProgressCodec::decodePayload)

    private fun loadFromDisk(profileId: Int, preloaded: StoredWatchProgressPayload? = null) {
        cancelMetadataResolution(resetProviderHistory = true)
        currentProfileId = profileId
        profileGeneration += 1L
        hasLoaded = true
        hasLoadedNuvioRemoteProgress = false
        providerMetadataOverlay.clear()
        local.clearLocalEntries()
        enrichment.clear()

        val pending = synchronized(persistLock) { pendingPersists[profileId] }
        val storedPayload = if (pending == null) preloaded ?: readStoredPayload(profileId) else null
        if (pending != null) {
            // A persist is still in flight: its snapshot is newer than the stored file.
            lastSuccessfulPushEpochMs = pending.lastSuccessfulPushEpochMs
            deltaCursorEventId = pending.deltaCursorEventId
            deltaInitialized = pending.deltaInitialized
            local.replaceLocalEntries(pending.entries)
            local.replaceDirtyProgressKeys(pending.dirtyProgressKeys)
        } else if (storedPayload != null) {
            lastSuccessfulPushEpochMs = storedPayload.lastSuccessfulPushEpochMs
            deltaCursorEventId = storedPayload.deltaCursorEventId
            deltaInitialized = storedPayload.deltaInitialized
            local.replaceLocalEntries(storedPayload.entries)
            local.replaceDirtyProgressKeys(storedPayload.dirtyProgressKeys)
        } else {
            lastSuccessfulPushEpochMs = 0L
            deltaCursorEventId = 0L
            deltaInitialized = false
        }
        log.d {
            "Loaded watch progress for profile $profileId: entries=${local.localEntryCount()} " +
                "deltaInitialized=$deltaInitialized cursor=$deltaCursorEventId lastPush=$lastSuccessfulPushEpochMs"
        }
        publish()
        resolveRemoteMetadata()
    }

    private fun activeOperationGeneration(profileId: Int): Long? {
        if (ProfileRepository.activeProfileId != profileId) return null
        if (!hasLoaded || currentProfileId != profileId) {
            loadFromDisk(profileId)
        }
        return profileGeneration
    }

    private fun isActiveOperation(profileId: Int, generation: Long): Boolean =
        currentProfileId == profileId &&
            profileGeneration == generation &&
            ProfileRepository.activeProfileId == profileId

    private fun isActiveMetadataTarget(
        profileId: Int,
        generation: Long,
        source: WatchProgressSource,
    ): Boolean = isActiveOperation(profileId, generation) && activeSource == source

    suspend fun pullFromServer(profileId: Int) {
        refreshForSource(
            profileId = profileId,
            source = activeSource,
            sourceChanged = false,
            force = false,
        )
    }

    suspend fun forceSnapshotRefreshFromServer(profileId: Int) {
        refreshForSource(
            profileId = profileId,
            source = activeSource,
            sourceChanged = false,
            force = true,
        )
    }

    suspend fun selectWatchProgressSource(profileId: Int, source: WatchProgressSource) {
        WatchProgressSourceCoordinator.selectSource(profileId = profileId, source = source)
    }

    suspend fun clearLocalAndForceSnapshotRefreshFromServer(profileId: Int) {
        ContinueWatchingEnrichmentCache.clearAll(profileId)
        WatchProgressSourceCoordinator.refreshActiveSource(profileId = profileId, force = true)
    }

    internal fun activateSource(source: WatchProgressSource) {
        TrackingProviderRegistry.ensureLoaded()
        TrackingSettingsRepository.ensureLoaded()
        TrackingProviderRegistry.progressProviders().forEach(TrackingProgressProvider::ensureLoaded)
        if (!hasLoaded) {
            loadFromDisk(ProfileRepository.activeProfileId)
        }
        if (activeSource == source) {
            publish()
            return
        }

        updateActiveSource(source)
        cancelMetadataResolution(resetProviderHistory = false)
        providerMetadataOverlay.clear()
        activeProgressProvider()?.onActivated() ?: run { hasLoadedNuvioRemoteProgress = false }
        publish()
        if (activeProgressProvider()?.providesCompleteMetadata != true) {
            resolveRemoteMetadata()
        }
    }

    internal suspend fun refreshForSource(
        profileId: Int,
        source: WatchProgressSource,
        sourceChanged: Boolean,
        force: Boolean,
    ): Boolean {
        ensureLoaded()
        if (currentProfileId != profileId) {
            loadFromDisk(profileId)
        }
        val operationGeneration = activeOperationGeneration(profileId) ?: run {
            log.d { "Skipping watch progress refresh for inactive profile $profileId" }
            return false
        }

        activateSource(source)
        activeProgressProvider()?.let { provider ->
            return refreshProviderSource(
                provider = provider,
                profileId = profileId,
                operationGeneration = operationGeneration,
                sourceChanged = sourceChanged,
                force = force,
            )
        }
        return refreshNuvioSource(
            profileId = profileId,
            operationGeneration = operationGeneration,
            force = force,
        )
    }

    private suspend fun refreshProviderSource(
        provider: TrackingProgressProvider,
        profileId: Int,
        operationGeneration: Long,
        sourceChanged: Boolean,
        force: Boolean,
    ): Boolean {
        if (!isProgressProviderAvailable(provider.providerId)) {
            log.d { "Skipping ${provider.providerId.storageId} progress refresh because it is unavailable" }
            return false
        }
        log.i {
            "Tracking progress refresh request profile=$profileId provider=${provider.providerId.storageId} " +
                "source=$activeSource sourceChanged=$sourceChanged force=$force " +
                "generation=$operationGeneration"
        }
        return try {
            provider.refresh(force = force, sourceChanged = sourceChanged)
            if (
                isActiveOperation(profileId, operationGeneration) &&
                activeSource.providerId == provider.providerId
            ) {
                publish()
            }
            val state = provider.snapshot()
            state.hasLoadedRemoteProgress && state.errorMessage == null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.e(error) { "Failed to refresh ${provider.providerId.storageId} watch progress" }
            false
        }
    }

    private fun activeProgressProvider(): TrackingProgressProvider? =
        activeSource.providerId?.let(TrackingProviderRegistry::progressProvider)

    private fun isProgressProviderAvailable(providerId: TrackingProviderId): Boolean =
        TrackingProviderRegistry.progressProvider(providerId) != null &&
            TrackingProviderRegistry.isAuthenticated(providerId)

    private suspend fun removeProviderProgress(
        provider: TrackingProgressProvider,
        entries: Collection<WatchProgressEntry>,
        reason: String,
    ) {
        try {
            provider.removeProgress(entries)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            log.e(error) {
                "Failed to $reason from ${provider.providerId.storageId}"
            }
        }
    }

    private suspend fun refreshNuvioSource(
        profileId: Int,
        operationGeneration: Long,
        force: Boolean,
    ): Boolean {
        val authState = AuthRepository.state.value
        if (authState !is AuthState.Authenticated || authState.isAnonymous) {
            // There is no upstream source for this account, so local state is authoritative.
            hasLoadedNuvioRemoteProgress = true
            publish()
            return true
        }

        return nuvioPullMutex.withLock {
            try {
                pullNuvioHistory(profileId, operationGeneration, force)
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                log.e(error) { "Failed to refresh Nuvio watch progress" }
                false
            }
        }
    }

    private suspend fun pullNuvioHistory(profileId: Int, generation: Long, force: Boolean) {
        val result = syncAdapter.pullHistory(
            profileId = profileId,
            initialCursor = deltaCursorEventId.takeIf { deltaInitialized && !force },
            isActive = { isActiveOperation(profileId, generation) },
            applySnapshot = { reset ->
                pullFullFromAdapter(profileId, reset, generation)
                isActiveOperation(profileId, generation)
            },
            applyChanges = { events ->
                val page = applyWatchProgressDeltaEvents(
                    events = events,
                    localEntry = local::localEntry,
                    isDirty = local::isDirty,
                    upsertLocalEntry = local::upsertLocalEntry,
                    removeLocalEntry = local::removeLocalEntry,
                    clearProgressDirty = local::clearProgressDirty,
                )
                log.d { "Watch progress changes profile=$profileId events=${events.size} result=$page" }
                page.changed
            },
            updateCursor = { cursor, afterSnapshot ->
                deltaCursorEventId = cursor
                deltaInitialized = true
                if (afterSnapshot) persist()
            },
            onCursorFailure = { error -> log.w { "Watch progress cursor unavailable: ${error.message}" } },
            onDeltaFallback = { error -> log.w { "Watch progress snapshot fallback: ${error.message}" } },
        )
        if (result !is HistoryPull.Changes) return
        hasLoaded = true
        val remoteReadinessChanged = !hasLoadedNuvioRemoteProgress
        hasLoadedNuvioRemoteProgress = true
        if (result.changed || remoteReadinessChanged) publish()
        if (result.changed || result.cursorAdvanced) persist()
        if (result.changed) resolveRemoteMetadata()
    }

    private suspend fun pullFullFromAdapter(
        profileId: Int,
        resetDeltaState: Boolean,
        operationGeneration: Long,
    ) {
        val serverEntries = syncAdapter.pull(profileId = profileId)
        if (!isActiveOperation(profileId, operationGeneration)) return
        log.d {
            "Watch progress snapshot fetched ${serverEntries.size} entries for profile $profileId " +
                "resetDeltaState=$resetDeltaState"
        }
        val localBeforePull = local.localEntriesSnapshot()
        val reconciliation = reconcileLocalProgressKeysWithSnapshot(
            serverEntries = serverEntries,
            localEntries = localBeforePull,
        )
        local.migrateDirtyProgressKeys(reconciliation.migratedKeys)
        val merged = mergeReconciledProgress(
            serverEntries = serverEntries,
            localEntries = reconciliation.entries,
            dirtyProgressKeys = local.dirtyProgressKeysSnapshot(),
        )
        local.replaceLocalEntries(merged.entries)
        local.acknowledgeKeys(merged.acknowledgedKeys)
        if (resetDeltaState) {
            deltaCursorEventId = 0L
            deltaInitialized = false
        }
        hasLoaded = true
        hasLoadedNuvioRemoteProgress = true
        publish()
        persist()
        resolveRemoteMetadata()
        log.d {
            "Watch progress snapshot applied for profile $profileId: entries=${local.localEntryCount()} " +
                "deltaInitialized=$deltaInitialized cursor=$deltaCursorEventId"
        }
    }

    private fun retryMetadataResolutionWhenAddonMetaProvidersReady(state: AddonsUiState) {
        if (!hasLoaded || activeProgressProvider()?.providesCompleteMetadata == true) return

        val readiness = state.metadataProviderReadiness()
        if (!readiness.isReady) return

        val fingerprint = readiness.fingerprint
        if (!metadataResolutionRetryCoordinator.requestForProviders(fingerprint)) return
        resolveRemoteMetadata()
    }

    private fun cancelMetadataResolution(resetProviderHistory: Boolean) {
        if (resetProviderHistory) {
            metadataResolutionRetryCoordinator.reset()
        } else {
            metadataResolutionRetryCoordinator.invalidateActiveResolution()
        }
        metadataResolutionJob?.cancel()
        metadataResolutionJob = null
    }

    private fun resolveRemoteMetadata() {
        val targetProfileId = currentProfileId
        val targetGeneration = profileGeneration
        val targetSource = activeSource
        val needsResolution = enrichment.pending(currentEntries())
        if (needsResolution.isEmpty()) return

        val providersAtStart = AddonRepository.uiState.value.metadataProviderReadiness()
        val resolutionGeneration = metadataResolutionRetryCoordinator.beginResolution(
            providerFingerprint = providersAtStart.fingerprint.takeIf { providersAtStart.isReady },
        )
        metadataResolutionJob?.cancel()
        metadataResolutionJob = syncScope.launch(start = CoroutineStart.LAZY) {
            try {
                if (!isActiveMetadataTarget(targetProfileId, targetGeneration, targetSource)) return@launch
                AddonRepository.initialize()
                val providerReadiness = AddonRepository.uiState.value.metadataProviderReadiness()
                if (providerReadiness.isReady) {
                    metadataResolutionRetryCoordinator.providersObservedBeforeFetch(
                        resolutionGeneration = resolutionGeneration,
                        providerFingerprint = providerReadiness.fingerprint,
                    )
                }
                enrichment.resolve(
                    source = targetSource,
                    needsResolution = needsResolution,
                    isCurrent = { isActiveMetadataTarget(targetProfileId, targetGeneration, targetSource) },
                    overlay = providerMetadataOverlay,
                    localEntry = local::localEntry,
                    upsertLocalEntry = local::upsertLocalEntry,
                    publish = ::publish,
                    persist = ::persist,
                )
            } finally {
                val currentReadiness = AddonRepository.uiState.value.metadataProviderReadiness()
                val shouldRetry = metadataResolutionRetryCoordinator.finishResolution(
                    resolutionGeneration = resolutionGeneration,
                    currentProviderFingerprint = currentReadiness.fingerprint.takeIf { currentReadiness.isReady },
                )
                if (shouldRetry && hasLoaded && activeProgressProvider()?.providesCompleteMetadata != true) {
                    resolveRemoteMetadata()
                }
            }
        }
        metadataResolutionJob?.start()
    }

    fun upsertPlaybackProgress(
        session: WatchProgressPlaybackSession,
        snapshot: PlayerPlaybackSnapshot,
        syncRemote: Boolean = true,
    ) {
        ensureLoaded()
        playbackWrites.record(session, snapshot, syncRemote)
    }

    fun flushPlaybackProgress(
        session: WatchProgressPlaybackSession,
        snapshot: PlayerPlaybackSnapshot,
        syncRemote: Boolean = true,
    ) = upsertPlaybackProgress(session, snapshot, syncRemote)

    private val editor: EditProgress = EditProgress(
        local = local,
        provider = ::activeProgressProvider,
        currentEntries = ::currentEntries,
        scope = syncScope,
        removeProviderProgress = ::removeProviderProgress,
        pushDeleteToServer = ::pushDeleteToServer,
        publish = ::publish,
        persist = ::persist,
    )

    fun applyExternalProgress(entries: List<WatchProgressEntry>) {
        ensureLoaded()
        editor.applyExternalProgress(entries)
    }

    fun clearProgress(videoId: String, parentMetaId: String? = null) {
        clearProgress(videoIds = listOf(videoId), parentMetaId = parentMetaId)
    }

    fun clearProgress(
        videoIds: Collection<String>,
        parentMetaId: String? = null,
    ) {
        ensureLoaded()
        editor.clearProgress(videoIds, parentMetaId)
    }

    fun removeProgress(
        contentId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) {
        ensureLoaded()
        editor.removeProgress(contentId, seasonNumber, episodeNumber)
    }

    fun progressForVideo(
        videoId: String,
        parentMetaId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): WatchProgressEntry? {
        ensureLoaded()
        return currentEntries().resolveProgressForVideo(
            videoId = videoId,
            parentMetaId = parentMetaId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
        )
    }

    fun resumeEntryForSeries(metaId: String): WatchProgressEntry? {
        ensureLoaded()
        return currentEntries().resumeEntryForSeries(metaId)
    }

    fun continueWatching(): List<WatchProgressEntry> {
        ensureLoaded()
        return currentEntries().continueWatchingEntries()
    }

    fun refreshEpisodeProgress(contentId: String, forceRefresh: Boolean = false) {
        ensureLoaded()
        val provider = activeProgressProvider() ?: return
        syncScope.launch {
            runCatching {
                provider.refreshEpisodeProgress(
                    contentId = contentId,
                    forceRefresh = forceRefresh,
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                log.w {
                    "Failed to refresh ${provider.providerId.storageId} episode progress " +
                        "for $contentId: ${error.message}"
                }
            }
        }
    }

    private val playbackWrites: RecordPlaybackProgress = RecordPlaybackProgress(
        provider = ::activeProgressProvider,
        nowMs = WatchProgressClock::nowEpochMs,
        isActive = { it == currentProfileId && it == ProfileRepository.activeProfileId },
        currentEntries = local::localEntriesSnapshot,
        storedIdentity = ::resolveStoredProfileProgressIdentity,
        saveStored = ::upsertStoredProfileProgress,
        remoteWrites = remoteWriteDeduplicator,
        restoreNextUp = { ContinueWatchingPreferencesRepository.removeDismissedNextUpKeysForContent(it) },
        clear = { videoId, parent -> clearProgress(videoId, parent) },
        updateLocal = { entry ->
            local.upsertLocalEntry(entry)
            local.markProgressDirty(entry)
        },
        publishAndPersist = {
            publish()
            persist()
        },
        enrichIfNeeded = { if (enrichment.shouldResolve(it)) resolveRemoteMetadata() },
        push = ::pushScrobbleToServer,
        recordHistory = { entry, sync -> WatchingActions.onProgressEntryUpdated(entry, sync) },
    )

    private fun upsertStoredProfileProgress(
        profileId: Int,
        entry: WatchProgressEntry,
    ): WatchProgressEntry {
        val payload = WatchProgressStorage.loadPayload(profileId).orEmpty().trim()
        val storedPayload = if (payload.isNotEmpty()) {
            WatchProgressCodec.decodePayload(payload)
        } else {
            StoredWatchProgressPayload()
        }
        val resolvedEntry = storedPayload.entries.resolveIdentityForUpsert(entry)
        val progressKey = resolvedEntry.resolvedProgressKey()
        val updatedEntries = storedPayload.entries
            .filterNot { it.resolvedProgressKey() == progressKey } + resolvedEntry
        WatchProgressStorage.savePayload(
            profileId,
            WatchProgressCodec.encodePayload(
                entries = updatedEntries,
                lastSuccessfulPushEpochMs = storedPayload.lastSuccessfulPushEpochMs,
                deltaCursorEventId = storedPayload.deltaCursorEventId,
                deltaInitialized = storedPayload.deltaInitialized,
                dirtyProgressKeys = storedPayload.dirtyProgressKeys + progressKey,
            ),
        )
        return resolvedEntry
    }

    private fun resolveStoredProfileProgressIdentity(
        profileId: Int,
        entry: WatchProgressEntry,
    ): WatchProgressEntry {
        val payload = WatchProgressStorage.loadPayload(profileId).orEmpty().trim()
        val storedEntries = if (payload.isEmpty()) {
            emptyList()
        } else {
            WatchProgressCodec.decodePayload(payload).entries
        }
        return storedEntries.resolveIdentityForUpsert(entry)
    }

    private fun pushScrobbleToServer(entry: WatchProgressEntry, profileId: Int) {
        if (ServerItemRef.isServerId(entry.parentMetaId)) return
        val operationGeneration = profileGeneration.takeIf { profileId == currentProfileId }
        accountScopeSnapshot().launch {
            runCatching {
                syncAdapter.push(profileId = profileId, entries = listOf(entry))
                recordSuccessfulPush(
                    profileId = profileId,
                    operationGeneration = operationGeneration,
                    entries = listOf(entry),
                )
            }.onFailure { e ->
                log.e(e) { "Failed to push watch progress scrobble" }
            }
        }
    }

    private fun pushDeleteToServer(entries: Collection<WatchProgressEntry>) {
        if (activeSource.providerId != null) return
        val entries = entries.filterNot { ServerItemRef.isServerId(it.parentMetaId) }
        val profileId = currentProfileId
        accountScopeSnapshot().launch {
            runCatching {
                if (entries.isEmpty()) return@runCatching
                syncAdapter.delete(profileId = profileId, entries = entries)
            }.onFailure { e ->
                log.e(e) { "Failed to push watch progress delete" }
            }
        }
    }

    private fun publish() {
        val entries = currentEntries()
        val sortedEntries = entries.sortedByDescending { it.lastUpdatedEpochMs }
        val providerSnapshot = activeProgressProvider()?.snapshot()
        _uiState.value = projectWatchProgressUiState(
            source = activeSource,
            entries = sortedEntries,
            providerSnapshot = providerSnapshot,
            hasLoadedNuvioRemoteProgress = hasLoadedNuvioRemoteProgress,
        )
    }

    private fun persist() {
        val profileId = currentProfileId
        val snapshot = PendingWatchProgressPayload(
            entries = local.localEntriesSnapshot(),
            lastSuccessfulPushEpochMs = lastSuccessfulPushEpochMs,
            deltaCursorEventId = deltaCursorEventId,
            deltaInitialized = deltaInitialized,
            dirtyProgressKeys = local.dirtyProgressKeysSnapshot(),
        )
        val pending = synchronized(persistLock) {
            persistSequence += 1
            snapshot.copy(sequence = persistSequence).also { pendingPersists[profileId] = it }
        }
        // The JSON encode and the SharedPreferences write run off the caller's dispatcher:
        // the player persists progress ticks from the main thread.
        syncScope.launch {
            val payload = WatchProgressCodec.encodePayload(
                entries = pending.entries,
                lastSuccessfulPushEpochMs = pending.lastSuccessfulPushEpochMs,
                deltaCursorEventId = pending.deltaCursorEventId,
                deltaInitialized = pending.deltaInitialized,
                dirtyProgressKeys = pending.dirtyProgressKeys,
            )
            synchronized(persistLock) {
                if (pending.sequence <= persistedSequence) return@synchronized
                persistedSequence = pending.sequence
                WatchProgressStorage.savePayload(profileId, payload)
                if (pendingPersists[profileId]?.sequence == pending.sequence) {
                    pendingPersists.remove(profileId)
                }
            }
        }
    }

    private fun recordSuccessfulPush(
        profileId: Int,
        operationGeneration: Long?,
        entries: Collection<WatchProgressEntry>,
    ) {
        if (profileId != currentProfileId) {
            acknowledgeStoredProfilePush(profileId = profileId, pushedEntries = entries)
            return
        }
        if (operationGeneration != profileGeneration) return
        val dirtyChanged = local.acknowledgeCurrentProfilePush(entries)
        val latestPushed = entries
            .asSequence()
            .map { entry -> entry.lastUpdatedEpochMs }
            .maxOrNull()
            ?: 0L
        val watermarkChanged = latestPushed > lastSuccessfulPushEpochMs
        if (watermarkChanged) {
            lastSuccessfulPushEpochMs = latestPushed
        }
        if (dirtyChanged || watermarkChanged) persist()
    }

    private fun acknowledgeStoredProfilePush(
        profileId: Int,
        pushedEntries: Collection<WatchProgressEntry>,
    ) {
        val payload = WatchProgressStorage.loadPayload(profileId).orEmpty().trim()
        if (payload.isEmpty()) return
        val storedPayload = WatchProgressCodec.decodePayload(payload)
        val storedByKey = storedPayload.entries.newestByProgressKey()
        val acknowledgedKeys = pushedEntries.mapNotNullTo(mutableSetOf()) { pushed ->
            val key = pushed.resolvedProgressKey()
            val current = storedByKey[key]
            key.takeIf { current == null || current.lastUpdatedEpochMs <= pushed.lastUpdatedEpochMs }
        }
        val remainingDirtyKeys = storedPayload.dirtyProgressKeys - acknowledgedKeys
        val latestPushed = pushedEntries.maxOfOrNull(WatchProgressEntry::lastUpdatedEpochMs) ?: 0L
        if (
            remainingDirtyKeys == storedPayload.dirtyProgressKeys &&
            latestPushed <= storedPayload.lastSuccessfulPushEpochMs
        ) {
            return
        }
        WatchProgressStorage.savePayload(
            profileId,
            WatchProgressCodec.encodePayload(
                entries = storedPayload.entries,
                lastSuccessfulPushEpochMs = maxOf(storedPayload.lastSuccessfulPushEpochMs, latestPushed),
                deltaCursorEventId = storedPayload.deltaCursorEventId,
                deltaInitialized = storedPayload.deltaInitialized,
                dirtyProgressKeys = remainingDirtyKeys,
            ),
        )
    }

    internal fun accountScopeSnapshot(): CoroutineScope = synchronized(accountScopeLock) {
        accountScope
    }

    private fun updateActiveSource(source: WatchProgressSource) {
        activeSource = source
        _activeSourceState.value = source
    }

    private fun currentEntries(): List<WatchProgressEntry> {
        val providerEntries = activeProgressProvider()
            ?.snapshot()
            ?.entries
            .orEmpty()
        val projectedEntries = projectWatchProgressSourceEntries(
            source = activeSource,
            nuvioEntries = local.localEntriesSnapshot(),
            providerEntries = providerEntries,
        )
        return if (activeSource.providerId == null) {
            projectedEntries
        } else {
            providerMetadataOverlay.project(source = activeSource, entries = projectedEntries)
        }
    }

    fun isDroppedShow(contentId: String): Boolean {
        return activeProgressProvider()?.isHiddenFromProgress(contentId) == true
    }

    fun showIdSiblings(): Map<String, Set<String>> = activeProgressProvider()?.showIdSiblings().orEmpty()

    fun activeProviderOwnsCompletedHistoryProjection(): Boolean =
        activeProgressProvider()?.ownsCompletedHistoryProjection == true

    fun activeProviderContinueWatchingCutoffEpochMs(
        daysCap: Int,
        nowEpochMs: Long,
    ): Long? = activeProgressProvider()?.continueWatchingCutoffEpochMs(daysCap, nowEpochMs)

    fun shouldUseAsNextUpSeed(entry: WatchProgressEntry, nowEpochMs: Long): Boolean =
        activeProgressProvider()?.shouldUseAsNextUpSeed(entry, nowEpochMs)
            ?: entry.shouldUseAsCompletedSeedForContinueWatching()

    suspend fun prepareNextUpProgressEntries(
        entries: List<WatchProgressEntry>,
        contentId: String,
    ): List<WatchProgressEntry> = activeProgressProvider()
        ?.prepareNextUpProgressEntries(entries, contentId)
        ?: entries

    private fun AddonsUiState.metadataProviderReadiness(): MetadataProviderReadiness {
        val enabled = addons.enabledAddons()
        val providers = enabled
            .mapNotNull { addon -> addon.manifest }
            .filter { manifest -> manifest.hasMetaResource() }
        return MetadataProviderReadiness(
            providers = providers,
        )
    }

    private fun AddonManifest.hasMetaResource(): Boolean =
        resources.any { resource -> resource.name == "meta" }

}

internal fun projectWatchProgressUiState(
    source: WatchProgressSource,
    entries: List<WatchProgressEntry>,
    providerSnapshot: TrackingProgressSnapshot?,
    hasLoadedNuvioRemoteProgress: Boolean,
): WatchProgressUiState = WatchProgressUiState(
    source = source,
    entries = entries,
    hiddenContentIds = providerSnapshot?.hiddenContentIds.orEmpty(),
    hasLoadedRemoteProgress =
        providerSnapshot?.hasLoadedRemoteProgress ?: hasLoadedNuvioRemoteProgress,
)

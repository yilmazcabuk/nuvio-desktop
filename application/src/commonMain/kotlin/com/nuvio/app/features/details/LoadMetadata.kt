package com.nuvio.app.features.details

import com.nuvio.app.features.addons.AddonCatalogState
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.addons.supportsResource
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.servers.ServerFailure
import com.nuvio.app.features.servers.ServerItemDetails
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.servers.serverFailure
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class LoadMetadata<Ratings>(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val ratings: () -> Ratings,
    private val fingerprint: (Ratings) -> String,
    private val needsRatings: (MetaDetails, String, Ratings) -> Boolean,
    private val enrichRatings: suspend (MetaDetails, String, Ratings) -> MetaDetails,
    private val serverDetails: suspend (ServerItemRef) -> ServerItemDetails,
    private val importWatchState: (ServerItemDetails) -> Unit,
    private val addons: () -> StateFlow<AddonCatalogState>,
    private val addonDetails: suspend (AddonManifest, String, String) -> MetaDetails,
    private val toImdb: suspend (Int, String) -> String?,
    private val enrichTmdb: suspend (MetaDetails, String) -> MetaDetails,
    private val fallbackTmdb: suspend (String, String) -> MetaDetails?,
    private val relatedOptions: () -> RelatedTitleOptions,
    private val simklRelated: suspend (MetaDetails, String, String) -> List<MetaPreview>,
    private val traktRelated: suspend (MetaDetails, String, String) -> List<MetaPreview>,
    private val display: (MetaDetails) -> MetaDetails,
    private val noProvider: suspend () -> String,
    private val loadFailed: suspend () -> String,
    private val serverError: suspend (ServerFailure) -> String,
    private val warn: (String) -> Unit,
) {
    private data class CachedMetaEntry(
        val baseMeta: MetaDetails,
        val metaScreenMeta: MetaDetails? = null,
        val metaScreenSettingsFingerprint: String? = null,
    )

    private val _uiState = MutableStateFlow(MetaDetailsUiState())
    val uiState: StateFlow<MetaDetailsUiState> = _uiState.asStateFlow()
    private var activeRequestKey: String? = null
    private val cachedMetaByRequestKey = mutableMapOf<String, CachedMetaEntry>()

    fun load(type: String, id: String) {
        val requestKey = "$type:$id"
        ServerItemRef.parse(id)?.let { ref ->
            loadServerMeta(requestKey, ref)
            return
        }
        val currentState = _uiState.value
        val mdbListSettings = ratings()
        val metaScreenSettingsFingerprint = fingerprint(mdbListSettings)

        cachedMetaByRequestKey[requestKey]?.let { cachedEntry ->
            cachedEntry.metaScreenMeta
                ?.takeIf { cachedEntry.metaScreenSettingsFingerprint == metaScreenSettingsFingerprint }
                ?.let { cachedMeta ->
                    _uiState.value = MetaDetailsUiState(meta = display(cachedMeta))
                    activeRequestKey = requestKey
                    return
                }

            val cachedBaseMeta = cachedEntry.baseMeta
            if (!shouldEnrichForMetaScreen(cachedBaseMeta, id, mdbListSettings)) {
                _uiState.value = MetaDetailsUiState(meta = display(cachedBaseMeta))
                activeRequestKey = requestKey
                return
            }

            if (currentState.isLoading && activeRequestKey == requestKey) {
                return
            }

            activeRequestKey = requestKey
            _uiState.value = MetaDetailsUiState(
                isLoading = true,
                meta = cachedBaseMeta,
            )

            scope.launch {
                val enrichedMeta = withContext(worker) {
                    enrichForMetaScreen(
                        requestKey = requestKey,
                        meta = cachedBaseMeta,
                        fallbackItemId = id,
                        fallbackItemType = type,
                        settings = mdbListSettings,
                        settingsFingerprint = metaScreenSettingsFingerprint,
                    )
                }
                _uiState.value = MetaDetailsUiState(meta = display(enrichedMeta))
                activeRequestKey = requestKey
            }
            return
        }

        if (currentState.meta?.type == type && currentState.meta.id == id && !currentState.isLoading) {
            activeRequestKey = requestKey
            return
        }

        if (currentState.isLoading && activeRequestKey == requestKey) {
            return
        }

        activeRequestKey = requestKey
        _uiState.value = MetaDetailsUiState(isLoading = true)

        scope.launch {
            val metaLookupId = resolveMetaLookupId(itemId = id, itemType = type)
            val manifests = findReadyMetaManifests(type = type, id = metaLookupId)

            if (manifests.isEmpty()) {
                val tmdbMeta = tryFetchTmdbFallbackMeta(type = type, id = id)
                if (tmdbMeta != null) {
                    publishLoadedMeta(
                        requestKey = requestKey,
                        meta = tmdbMeta,
                        fallbackItemId = id,
                        fallbackItemType = type,
                        mdbListSettings = mdbListSettings,
                        metaScreenSettingsFingerprint = metaScreenSettingsFingerprint,
                    )
                    return@launch
                }

                warn("No addon provides meta for type=$type id=$id")
                _uiState.value = MetaDetailsUiState(
                    errorMessage = noProvider(),
                )
                activeRequestKey = null
                return@launch
            }

            val result = withContext(worker) {
                resolveMetaFromManifests(type, manifests) { manifest ->
                    tryFetchMeta(manifest, type, metaLookupId)
                }
            }
            if (result != null) {
                publishLoadedMeta(
                    requestKey = requestKey,
                    meta = result,
                    fallbackItemId = metaLookupId,
                    fallbackItemType = type,
                    mdbListSettings = mdbListSettings,
                    metaScreenSettingsFingerprint = metaScreenSettingsFingerprint,
                )
                return@launch
            }

            val tmdbMeta = tryFetchTmdbFallbackMeta(type = type, id = id)
            if (tmdbMeta != null) {
                publishLoadedMeta(
                    requestKey = requestKey,
                    meta = tmdbMeta,
                    fallbackItemId = id,
                    fallbackItemType = type,
                    mdbListSettings = mdbListSettings,
                    metaScreenSettingsFingerprint = metaScreenSettingsFingerprint,
                )
                return@launch
            }

            _uiState.value = MetaDetailsUiState(
                errorMessage = loadFailed(),
            )
            activeRequestKey = null
        }
    }

    fun peek(type: String, id: String): MetaDetails? {
        val requestKey = "$type:$id"
        val currentMeta = _uiState.value.meta?.takeIf { it.type == type && it.id == id }
        if (currentMeta != null) return currentMeta

        val metaScreenSettingsFingerprint = fingerprint(ratings())
        val cachedEntry = cachedMetaByRequestKey[requestKey] ?: return null
        val cachedMeta = cachedEntry.metaScreenMeta
            ?.takeIf { cachedEntry.metaScreenSettingsFingerprint == metaScreenSettingsFingerprint }
            ?: cachedEntry.baseMeta
        return display(cachedMeta)
    }

    /** Store a known result under the original lookup key, including any provider alias. */
    fun cache(type: String, id: String, base: MetaDetails, enriched: MetaDetails? = null) {
        cachedMetaByRequestKey["$type:$id"] = CachedMetaEntry(
            baseMeta = base,
            metaScreenMeta = enriched,
            metaScreenSettingsFingerprint = enriched?.let { fingerprint(ratings()) },
        )
    }

    fun clear() {
        activeRequestKey = null
        cachedMetaByRequestKey.clear()
        _uiState.value = MetaDetailsUiState()
    }

    suspend fun fetch(type: String, id: String, cacheResult: Boolean = true): MetaDetails? {
        val requestKey = "$type:$id"
        cachedMetaByRequestKey[requestKey]?.let { return it.baseMeta }
        ServerItemRef.parse(id)?.let { ref ->
            return runCatching { serverDetails(ref).meta }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
                ?.also { if (cacheResult) cache(type, id, it) }
        }

        val metaLookupId = resolveMetaLookupId(itemId = id, itemType = type)
        val manifests = findReadyMetaManifests(type = type, id = metaLookupId)

        val meta = resolveMetaFromManifests(type, manifests) { manifest ->
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                tryFetchMeta(manifest, type, metaLookupId)
            }
        }

        return (meta ?: tryFetchTmdbFallbackMeta(type = type, id = id))?.also { result ->
            if (cacheResult) {
                cache(type, id, result)
            }
        }
    }

    private fun loadServerMeta(requestKey: String, ref: ServerItemRef) {
        if (_uiState.value.isLoading && activeRequestKey == requestKey) return
        activeRequestKey = requestKey
        _uiState.value = MetaDetailsUiState(
            isLoading = true,
            meta = cachedMetaByRequestKey[requestKey]?.baseMeta,
        )
        scope.launch {
            val result = runCatching { serverDetails(ref) }
            if (activeRequestKey != requestKey) return@launch
            result.fold(
                onSuccess = { details ->
                    val meta = details.meta
                    importWatchState(details)
                    cachedMetaByRequestKey[requestKey] = CachedMetaEntry(baseMeta = meta)
                    _uiState.value = MetaDetailsUiState(meta = meta)
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    warn("Server details failed: ${error.serverFailure()}")
                    val cached = cachedMetaByRequestKey[requestKey]?.baseMeta
                    _uiState.value = MetaDetailsUiState(
                        meta = cached,
                        errorMessage = if (cached == null) serverError(error.serverFailure()) else null,
                    )
                    if (cached == null) activeRequestKey = null
                },
            )
        }
    }

    private companion object {
        private const val FETCH_TIMEOUT_MS = 5_000L
        private const val METADATA_PROVIDER_READY_TIMEOUT_MS = 10_000L
        private const val TMDB_ENRICH_TIMEOUT_MS = 5_000L
        private const val MDBLIST_ENRICH_TIMEOUT_MS = 5_000L
    }

    private suspend fun tryFetchMeta(manifest: AddonManifest, type: String, id: String): MetaDetails? =
        try {
            val result = addonDetails(manifest, type, id)
            withTimeoutOrNull(TMDB_ENRICH_TIMEOUT_MS) { enrichTmdb(result, id) } ?: result
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            warn("Failed to load metadata from ${manifest.id}: ${error.message}")
            null
        }

    private suspend fun findReadyMetaManifests(type: String, id: String): List<AddonManifest> {
        val states = addons()

        findMetaManifests(states.value, type, id).takeIf { it.isNotEmpty() }?.let { return it }

        if (!states.value.hasPendingEnabledAddonManifests()) {
            return emptyList()
        }

        val readyState = withTimeoutOrNull(METADATA_PROVIDER_READY_TIMEOUT_MS) {
            states.first { state ->
                findMetaManifests(state, type, id).isNotEmpty() ||
                    !state.hasPendingEnabledAddonManifests()
            }
        } ?: states.value

        return findMetaManifests(readyState, type, id)
    }

    private fun findMetaManifests(state: AddonCatalogState, type: String, id: String): List<AddonManifest> =
        state.addons
            .enabledAddons()
            .mapNotNull { it.manifest }
            .filter { manifest -> manifest.supportsResource("meta", type, id) }

    private fun AddonCatalogState.hasPendingEnabledAddonManifests(): Boolean =
        addons.enabledAddons().any { addon -> addon.manifest == null && addon.isRefreshing }

    private suspend fun resolveMetaLookupId(itemId: String, itemType: String): String {
        val tmdbId = itemId
            .takeIf { it.startsWith("tmdb:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.substringBefore(':')
            ?.toIntOrNull()
            ?: return itemId

        return withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            toImdb(tmdbId, itemType)
        }
            ?.takeIf { it.isNotBlank() }
            ?: itemId
    }

    private suspend fun tryFetchTmdbFallbackMeta(type: String, id: String): MetaDetails? =
        withTimeoutOrNull(TMDB_ENRICH_TIMEOUT_MS) { fallbackTmdb(type, id) }

    private suspend fun publishLoadedMeta(
        requestKey: String,
        meta: MetaDetails,
        fallbackItemId: String,
        fallbackItemType: String,
        mdbListSettings: Ratings,
        metaScreenSettingsFingerprint: String,
    ) {
        val cachedEntry = CachedMetaEntry(baseMeta = meta)
        cachedMetaByRequestKey[requestKey] = cachedEntry

        if (!shouldEnrichForMetaScreen(meta, fallbackItemId, mdbListSettings)) {
            _uiState.value = MetaDetailsUiState(meta = display(meta))
            activeRequestKey = requestKey
            return
        }

        _uiState.value = MetaDetailsUiState(
            isLoading = true,
            meta = meta,
        )
        val enrichedMeta = withContext(worker) {
            enrichForMetaScreen(
                requestKey = requestKey,
                meta = meta,
                fallbackItemId = fallbackItemId,
                fallbackItemType = fallbackItemType,
                settings = mdbListSettings,
                settingsFingerprint = metaScreenSettingsFingerprint,
            )
        }
        cachedMetaByRequestKey[requestKey] = cachedEntry.copy(
            metaScreenMeta = enrichedMeta,
            metaScreenSettingsFingerprint = metaScreenSettingsFingerprint,
        )
        _uiState.value = MetaDetailsUiState(meta = display(enrichedMeta))
        activeRequestKey = requestKey
    }

    private suspend fun enrichForMetaScreen(
        requestKey: String,
        meta: MetaDetails,
        fallbackItemId: String,
        fallbackItemType: String,
        settings: Ratings,
        settingsFingerprint: String,
    ): MetaDetails {
        val mdbListEnrichedMeta = withTimeoutOrNull(MDBLIST_ENRICH_TIMEOUT_MS) {
            enrichRatings(meta, fallbackItemId, settings)
        } ?: meta
        val enrichedMeta = applyMoreLikeThisSource(
            meta = mdbListEnrichedMeta,
            fallbackItemId = fallbackItemId,
            fallbackItemType = fallbackItemType,
        )

        cachedMetaByRequestKey[requestKey] = cachedMetaByRequestKey[requestKey]
            ?.copy(
                metaScreenMeta = enrichedMeta,
                metaScreenSettingsFingerprint = settingsFingerprint,
            )
            ?: CachedMetaEntry(
                baseMeta = meta,
                metaScreenMeta = enrichedMeta,
                metaScreenSettingsFingerprint = settingsFingerprint,
            )

        return enrichedMeta
    }

    private suspend fun applyMoreLikeThisSource(
        meta: MetaDetails,
        fallbackItemId: String,
        fallbackItemType: String,
    ): MetaDetails {
        val source = relatedOptions().source(meta, fallbackItemType)
        val items = try {
            when (source) {
                MoreLikeThisSource.SIMKL -> simklRelated(meta, fallbackItemId, fallbackItemType)
                MoreLikeThisSource.TRAKT -> traktRelated(meta, fallbackItemId, fallbackItemType)
                MoreLikeThisSource.TMDB -> meta.moreLikeThis
                null -> emptyList()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            warn("Failed to load related titles for ${meta.id}: ${error.message}")
            emptyList()
        }
        return meta.copy(moreLikeThis = items, moreLikeThisSource = source.takeIf { items.isNotEmpty() })
    }

    private fun shouldEnrichForMetaScreen(meta: MetaDetails, fallbackItemId: String, settings: Ratings): Boolean =
        needsRatings(meta, fallbackItemId, settings) || relatedOptions().shouldEnrich(meta)

    fun findEmbeddedStreams(videoId: String): List<StreamItem> =
        _uiState.value.meta?.embeddedStreams(videoId).orEmpty()
}

package com.nuvio.app.features.home

import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.catalog.CatalogPages
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.collection.Collection
import com.nuvio.app.features.collection.CollectionSource
import com.nuvio.app.features.collection.catalogRouteKey
import com.nuvio.app.features.collection.findCollectionCatalog
import kotlin.math.absoluteValue
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class LoadHome(
    private val scope: CoroutineScope,
    private val catalog: CatalogPages,
    private val settings: () -> HomeCatalogSettingsSnapshot,
    private val collections: () -> List<Collection>,
    private val addons: () -> List<ManagedAddon>,
    private val buildDefinitions: (List<ManagedAddon>) -> List<HomeCatalogDefinition>,
    private val today: () -> String,
    private val posterPattern: () -> String,
    private val withPosters: (List<MetaPreview>, String) -> List<MetaPreview>,
    private val reapplyPosters: (List<MetaPreview>, String) -> List<MetaPreview>,
    private val filterReleased: (List<MetaPreview>, String) -> List<MetaPreview>,
) {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var activeRequestKey: String? = null
    private var loadedRequestKey: String? = null
    private var currentRequestKey: String? = null
    private var currentDefinitions: List<HomeCatalogDefinition> = emptyList()
    private var cachedSections: Map<String, HomeCatalogSection> = emptyMap()
    private var cachedCollectionHeroItems: List<MetaPreview> = emptyList()
    private var collectionHeroJob: Job? = null
    private var collectionHeroRequestKey: String? = null
    private var lastPublishedCatalogHeroEmpty: Boolean = true
    private var lastErrorMessage: String? = null

    fun refresh(
        addons: List<ManagedAddon>,
        force: Boolean = false,
        definitions: List<HomeCatalogDefinition>? = null,
    ) {
        val activeAddons = addons.filter { it.enabled }
        val requests = definitions ?: buildDefinitions(activeAddons)
        currentDefinitions = requests
        val requestCacheKeys = requests.mapTo(mutableSetOf(), HomeCatalogDefinition::cacheKey)
        cachedSections = cachedSections.filterKeys(requestCacheKeys::contains)
        // Sorted: the server's addon list can come back in another order, which does not change
        // what the home has to load (rows are ordered by the home settings when published).
        val requestKey = requests.map(HomeCatalogDefinition::cacheKey).sorted().joinToString(separator = "|")
        currentRequestKey = requestKey

        if (!force && activeRequestKey == requestKey && _uiState.value.isLoading) return
        if (!force && loadedRequestKey == requestKey && !_uiState.value.isLoading) {
            // Same catalogs as the rows already loaded, for example after an addon was renamed:
            // show the new names without fetching every catalog again.
            publishCurrentState(isLoading = false, requestKey = requestKey)
            return
        }
        loadedRequestKey = null
        activeRequestKey = requestKey

        if (requests.isEmpty()) {
            activeJob?.cancel()
            activeJob = null
            activeRequestKey = null
            cachedSections = emptyMap()
            lastErrorMessage = null
            publishCurrentState(
                isLoading = false,
                requestKey = requestKey,
            )
            ensureCollectionHeroFallback(
                addons = activeAddons,
                forceRefresh = force,
                refreshSources = true,
                requestKey = requestKey,
            )
            return
        }

        activeJob?.cancel()
        val pendingKeys = requests.asSequence()
            .filter { it.cacheKey !in cachedSections }
            .mapTo(mutableSetOf(), HomeCatalogDefinition::key)
        _uiState.update {
            it.copy(isLoading = true, errorMessage = null, pendingCatalogKeys = pendingKeys.toSet(), hasCatalogResult = false)
        }
        activeJob = scope.launch {
            val settingsSnapshot = settings()
            val prioritizedRequests = prioritizeDefinitions(
                definitions = requests,
                snapshot = settingsSnapshot,
            )
            val loadedSections = linkedMapOf<String, HomeCatalogSection>().apply {
                putAll(cachedSections)
            }
            val heroSourceKeys = prioritizedRequests
                .filter { definition ->
                    settingsSnapshot.heroEnabled &&
                        settingsSnapshot.preferences[definition.key]?.heroSourceEnabled != false
                }
                .mapTo(mutableSetOf(), HomeCatalogDefinition::cacheKey)
            val attemptedKeys = mutableSetOf<String>()
            val desktopContinuations = mutableMapOf<String, DesktopRowContinuation>()
            var heroSourcesPublished = false
            var firstErrorMessage: String? = null

            // Publish the top rows individually. Each pending key keeps its place on screen even
            // if a lower priority catalog finishes first. Batch updates further down the page.
            val firstRowKeys = prioritizedRequests
                .take(HOME_CATALOG_FETCH_BATCH_SIZE)
                .mapTo(mutableSetOf(), HomeCatalogDefinition::cacheKey)
            val finished = Channel<Pair<HomeCatalogDefinition, Result<LoadedHomeRow>>>(Channel.UNLIMITED)
            val slots = Semaphore(HOME_CATALOG_FETCH_BATCH_SIZE)
            val fetches = prioritizedRequests.map { request ->
                launch {
                    slots.withPermit {
                        finished.send(request to runCatching { request.toRow(forceRefresh = force) })
                    }
                }
            }
            var finishedSincePublish = 0

            repeat(prioritizedRequests.size) { index ->
                val (request, result) = finished.receive()
                if (activeRequestKey != requestKey) {
                    fetches.forEach(Job::cancel)
                    return@launch
                }

                result.getOrNull()?.let { row ->
                    val cacheKey = request.cacheKey
                    val earlier = loadedSections[cacheKey]
                    if (!force && earlier != null && earlier.continuesWith(row.section)) {
                        desktopContinuations.remove(cacheKey)
                    } else {
                        loadedSections[cacheKey] = row.section
                        val continuation = row.continuation
                        if (continuation != null) {
                            desktopContinuations[cacheKey] = continuation
                        } else {
                            desktopContinuations.remove(cacheKey)
                        }
                    }
                }
                if (firstErrorMessage == null) {
                    firstErrorMessage = result.exceptionOrNull()?.message
                }
                attemptedKeys += request.cacheKey
                pendingKeys -= request.key
                finishedSincePublish++
                val heroSourcesResolved = attemptedKeys.containsAll(heroSourceKeys)
                if (index == prioritizedRequests.lastIndex) return@repeat
                if (
                    request.cacheKey in firstRowKeys ||
                    _uiState.value.sections.isEmpty() ||
                    finishedSincePublish >= HOME_CATALOG_FETCH_BATCH_SIZE * HOME_CATALOG_PUBLISH_INTERVAL ||
                    (heroSourcesResolved && !heroSourcesPublished)
                ) {
                    cachedSections = loadedSections.toMap()
                    lastErrorMessage = firstErrorMessage
                    publishCurrentState(
                        isLoading = true,
                        requestKey = requestKey,
                        heroSourcesResolved = heroSourcesResolved,
                        keepHeroItems = heroSourcesPublished,
                        pendingCatalogKeys = pendingKeys.toSet(),
                    )
                    heroSourcesPublished = heroSourcesResolved
                    finishedSincePublish = 0
                }
            }

            if (activeRequestKey != requestKey) return@launch

            cachedSections = loadedSections.toMap()
            lastErrorMessage = firstErrorMessage
            activeRequestKey = null
            loadedRequestKey = requestKey
            publishCurrentState(
                isLoading = false,
                requestKey = requestKey,
                keepHeroItems = heroSourcesPublished,
            )
            ensureCollectionHeroFallback(
                addons = activeAddons,
                forceRefresh = force,
                refreshSources = true,
                requestKey = requestKey,
            )
            if (desktopContinuations.isNotEmpty()) {
                completeDesktopRows(
                    definitions = prioritizedRequests,
                    continuations = desktopContinuations,
                    requestKey = requestKey,
                    forceRefresh = force,
                )
            }
        }
    }

    fun applyCurrentSettings() {
        publishCurrentState(
            isLoading = _uiState.value.isLoading,
            requestKey = currentRequestKey,
        )
        ensureCollectionHeroFallback(
            addons = addons().filter { it.enabled },
            forceRefresh = false,
            refreshSources = false,
            requestKey = currentRequestKey,
        )
    }

    fun clear() {
        activeJob?.cancel()
        activeJob = null
        activeRequestKey = null
        loadedRequestKey = null
        currentRequestKey = null
        currentDefinitions = emptyList()
        cachedSections = emptyMap()
        cachedCollectionHeroItems = emptyList()
        collectionHeroJob?.cancel()
        collectionHeroJob = null
        collectionHeroRequestKey = null
        lastPublishedCatalogHeroEmpty = true
        lastErrorMessage = null
        _uiState.value = HomeUiState()
    }

    private fun publishCurrentState(
        isLoading: Boolean,
        requestKey: String?,
        heroSourcesResolved: Boolean = !isLoading,
        keepHeroItems: Boolean = false,
        pendingCatalogKeys: Set<String> = if (isLoading) _uiState.value.pendingCatalogKeys else emptySet(),
    ) {
        val snapshot = settings()
        val preferences = snapshot.preferences
        val todayIsoDate = if (snapshot.hideUnreleasedContent) today() else null
        val posterPattern = posterPattern()
        fun HomeCatalogSection.withReleaseFilter(): HomeCatalogSection =
            if (todayIsoDate == null) this else copy(items = filterReleased(items, todayIsoDate))
        fun HomeCatalogSection.withPosterOverlay(): HomeCatalogSection =
            copy(items = reapplyPosters(items, posterPattern))

        val sections = currentDefinitions
            .sortedBy { definition -> preferences[definition.key]?.order ?: Int.MAX_VALUE }
            .mapNotNull { definition ->
                val preference = preferences[definition.key]
                if (preference?.enabled == false) return@mapNotNull null

                val section = cachedSections[definition.cacheKey]
                    ?.withPosterOverlay()
                    ?.withReleaseFilter()
                    ?: return@mapNotNull null
                if (section.items.isEmpty()) return@mapNotNull null
                val customTitle = preference?.customTitle.orEmpty()
                section.copy(
                    title = customTitle.ifBlank { definition.titleFor(snapshot.showCatalogType) },
                    // The addon name is not part of the cache key, so a rename shows up here.
                    subtitle = definition.addonName,
                    addonName = definition.addonName,
                )
            }

        // Once all banner sources have answered, unrelated rows cannot affect their ordering.
        if (snapshot.heroEnabled && (keepHeroItems || !heroSourcesResolved) && _uiState.value.heroItems.isNotEmpty()) {
            _uiState.value = HomeUiState(
                isLoading = isLoading,
                heroItems = _uiState.value.heroItems,
                sections = sections,
                pendingCatalogKeys = pendingCatalogKeys,
                hasCatalogResult = !isLoading && requestKey != null,
                errorMessage = if (sections.isEmpty()) lastErrorMessage else null,
            )
            return
        }

        val catalogHeroItems = if (snapshot.heroEnabled) {
            val heroRandom = Random((requestKey?.hashCode() ?: 0).absoluteValue + 1)
            val candidates = currentDefinitions
                .filter { definition -> preferences[definition.key]?.heroSourceEnabled != false }
                .mapNotNull { definition -> cachedSections[definition.cacheKey] }
                .map { section -> section.withPosterOverlay().withReleaseFilter() }
                .flatMap { section -> section.items }
                .distinctBy(MetaPreview::stableKey)
                .shuffled(heroRandom)
            // A single preview lets the banner open before the slowest source. Preserve its
            // position when the rest arrive, as long as it still passes the user's filters.
            val preview = _uiState.value.takeIf { it.isLoading }?.heroItems?.singleOrNull()
            val anchor = preview?.let { first -> candidates.find { it.stableKey() == first.stableKey() } }
            when {
                !heroSourcesResolved -> candidates.take(1)
                anchor != null -> (listOf(anchor) + (candidates - anchor)).take(HOME_HERO_ITEM_LIMIT)
                else -> candidates.take(HOME_HERO_ITEM_LIMIT)
            }
        } else {
            emptyList()
        }
        lastPublishedCatalogHeroEmpty = snapshot.heroEnabled && catalogHeroItems.isEmpty()
        val heroItems = when {
            !snapshot.heroEnabled -> emptyList()
            else -> catalogHeroItems.ifEmpty { cachedCollectionHeroItems }
        }

        val nextState = HomeUiState(
            isLoading = isLoading,
            heroItems = heroItems,
            sections = sections,
            pendingCatalogKeys = pendingCatalogKeys,
            hasCatalogResult = !isLoading && requestKey != null,
            errorMessage = if (sections.isEmpty()) lastErrorMessage else null,
        )
        if (_uiState.value != nextState) _uiState.value = nextState
    }

    private suspend fun HomeCatalogDefinition.toRow(forceRefresh: Boolean): LoadedHomeRow {
        serverConnectionId?.let { connectionId -> return LoadedHomeRow(toServerSection(connectionId)) }
        val pattern = posterPattern()
        val page = catalog.addon(
            manifestUrl = manifestUrl,
            type = type,
            catalogId = catalogId,
            maxItems = DESKTOP_HOME_ROW_ITEM_LIMIT,
            forceRefresh = forceRefresh,
        )
        val items = if (pattern.isNotBlank()) withPosters(page.items, pattern) else page.items
        if (items.isEmpty()) {
            return LoadedHomeRow(HomeCatalogSection(
                key = key,
                title = defaultTitle,
                subtitle = addonName,
                addonName = addonName,
                target = CatalogTarget.Addon(
                    manifestUrl = manifestUrl,
                    contentType = type,
                    catalogId = catalogId,
                    supportsPagination = supportsPagination,
                ),
                items = emptyList(),
                availableItemCount = 0,
                hasMore = false,
            ))
        }

        val section = HomeCatalogSection(
            key = key,
            title = defaultTitle,
            subtitle = addonName,
            addonName = addonName,
            target = CatalogTarget.Addon(
                manifestUrl = manifestUrl,
                contentType = type,
                catalogId = catalogId,
                supportsPagination = supportsPagination,
            ),
            items = items,
            availableItemCount = page.rawItemCount,
            hasMore = supportsPagination && page.nextSkip != null,
        )
        return LoadedHomeRow(
            section = section,
            continuation = desktopRowContinuation(supportsPagination, page, items.size),
        )
    }

    /**
     * Completes desktop rows that were shown with their first page only, a batch at a time,
     * publishing after each batch. Stops when a newer home load has started.
     */
    private suspend fun completeDesktopRows(
        definitions: List<HomeCatalogDefinition>,
        continuations: Map<String, DesktopRowContinuation>,
        requestKey: String,
        forceRefresh: Boolean,
    ) = coroutineScope {
        val pending = definitions.mapNotNull { definition ->
            continuations[definition.cacheKey]?.let { continuation -> definition to continuation }
        }
        pending.chunked(HOME_CATALOG_FETCH_BATCH_SIZE).forEach { batch ->
            if (currentRequestKey != requestKey) return@coroutineScope
            val pages = batch.map { (definition, continuation) ->
                async {
                    val loadedItemCount = cachedSections[definition.cacheKey]?.items?.size
                        ?: return@async null
                    runCatching {
                        loadRemainingDesktopRow(continuation, loadedItemCount) { skip, limit ->
                            catalog.addon(
                                manifestUrl = definition.manifestUrl,
                                type = definition.type,
                                catalogId = definition.catalogId,
                                skip = skip,
                                maxItems = limit,
                                forceRefresh = forceRefresh,
                            )
                        }
                    }.getOrNull()?.let { page -> Triple(definition.cacheKey, continuation, page) }
                }
            }.awaitAll().filterNotNull()
            if (currentRequestKey != requestKey) return@coroutineScope

            val pattern = posterPattern()
            val updated = cachedSections.toMutableMap()
            var changed = false
            pages.forEach { (cacheKey, continuation, page) ->
                val section = updated[cacheKey] ?: return@forEach
                val laterItems = if (pattern.isNotBlank()) withPosters(page.items, pattern) else page.items
                val extended = section.extendedWith(page.copy(items = laterItems), continuation)
                if (extended != section) {
                    updated[cacheKey] = extended
                    changed = true
                }
            }
            if (changed) {
                cachedSections = updated
                // The hero was picked when the home appeared; growing rows must not reshuffle it.
                publishCurrentState(isLoading = false, requestKey = requestKey, keepHeroItems = true)
            }
        }
    }

    private class LoadedHomeRow(
        val section: HomeCatalogSection,
        /** Set for desktop rows shown with their first page only. */
        val continuation: DesktopRowContinuation? = null,
    )

    private suspend fun HomeCatalogDefinition.toServerSection(connectionId: String): HomeCatalogSection {
        val target = CatalogTarget.Server(connectionId, catalogId, type)
        val page = catalog.server(target, skip = 0, limit = HOME_CATALOG_PREVIEW_FETCH_LIMIT)
        return HomeCatalogSection(
            key = key,
            title = defaultTitle,
            subtitle = addonName,
            addonName = addonName,
            target = target,
            items = page.items,
            availableItemCount = page.rawItemCount,
            hasMore = page.nextSkip != null,
        )
    }

    private fun ensureCollectionHeroFallback(
        addons: List<ManagedAddon>,
        forceRefresh: Boolean,
        refreshSources: Boolean,
        requestKey: String?,
    ) {
        if (!lastPublishedCatalogHeroEmpty) return
        val snapshot = settings()
        if (!snapshot.heroEnabled) return
        val collections = enabledCollectionsForHero(snapshot)
        if (collections.isEmpty()) {
            cachedCollectionHeroItems = emptyList()
            collectionHeroRequestKey = null
            return
        }

        val nextRequestKey = collectionHeroRequestKey(
            collections = collections,
            addons = addons,
            snapshot = snapshot,
            requestKey = requestKey,
        )
        if (!refreshSources && collectionHeroRequestKey == nextRequestKey) return

        collectionHeroJob?.cancel()
        collectionHeroRequestKey = nextRequestKey
        cachedCollectionHeroItems = emptyList()
        publishCurrentState(
            isLoading = _uiState.value.isLoading,
            requestKey = requestKey,
        )

        collectionHeroJob = scope.launch {
            cachedCollectionHeroItems = loadCollectionHero(collectionHeroSources(collections), nextRequestKey) { source ->
                source.resolveCollectionHeroItems(addons = addons, forceRefresh = forceRefresh)
            }
            publishCurrentState(
                isLoading = _uiState.value.isLoading,
                requestKey = requestKey,
            )
        }
    }

    private fun enabledCollectionsForHero(snapshot: HomeCatalogSettingsSnapshot): List<Collection> {
        val preferences = snapshot.preferences
        return collections()
            .filter { collection ->
                collection.folders.isNotEmpty() &&
                    preferences["collection_${collection.id}"]?.enabled != false
            }
            .sortedBy { collection ->
                preferences["collection_${collection.id}"]?.order ?: Int.MAX_VALUE
            }
    }

    private fun collectionHeroSources(collections: List<Collection>): List<CollectionSource> =
        collections
            .flatMap { collection -> collection.folders }
            .flatMap { folder -> folder.resolvedSources }

    private suspend fun CollectionSource.resolveCollectionHeroItems(
        addons: List<ManagedAddon>,
        forceRefresh: Boolean,
    ): List<MetaPreview> {
        val page = when {
            isTmdb -> catalog.tmdb(source = this, page = 1)
            isTrakt -> catalog.trakt(source = this, page = 1)
            else -> {
                val catalogSource = addonCatalogSource() ?: return emptyList()
                val resolvedCatalog = addons.findCollectionCatalog(catalogSource) ?: return emptyList()
                catalog.addon(
                    manifestUrl = resolvedCatalog.addon.manifestUrl,
                    type = catalogSource.type,
                    catalogId = catalogSource.catalogId,
                    genre = catalogSource.genre,
                    maxItems = HOME_COLLECTION_HERO_SOURCE_ITEM_LIMIT,
                    forceRefresh = forceRefresh,
                )
            }
        }
        val items = page.items
        return if (settings().hideUnreleasedContent) {
            filterReleased(items, today())
        } else {
            items
        }
    }

    private fun collectionHeroRequestKey(
        collections: List<Collection>,
        addons: List<ManagedAddon>,
        snapshot: HomeCatalogSettingsSnapshot,
        requestKey: String?,
    ): String = buildString {
        append(requestKey.orEmpty())
        append("|hideUnreleased=")
        append(snapshot.hideUnreleasedContent)
        append("|collections=")
        collections.forEach { collection ->
            val preference = snapshot.preferences["collection_${collection.id}"]
            append(collection.id)
            append(":")
            append(preference?.order ?: Int.MAX_VALUE)
            append(":")
            collection.folders.forEach { folder ->
                append(folder.id)
                append("[")
                folder.resolvedSources.forEach { source ->
                    append(collectionSourceKey(source))
                    append(",")
                }
                append("]")
            }
            append(";")
        }
        append("|addons=")
        addons.forEach { addon ->
            append(addon.manifest?.id.orEmpty())
            append(":")
            append(addon.manifestUrl)
            append(":")
            append(addon.manifest?.catalogs?.size ?: 0)
            append(";")
        }
    }

    private fun collectionSourceKey(source: CollectionSource): String =
        source.catalogRouteKey()
}

private const val HOME_CATALOG_FETCH_BATCH_SIZE = 4
private const val HOME_CATALOG_PREVIEW_FETCH_LIMIT = 18
private const val HOME_CATALOG_PUBLISH_INTERVAL = 2

private fun prioritizeDefinitions(
    definitions: List<HomeCatalogDefinition>,
    snapshot: HomeCatalogSettingsSnapshot,
): List<HomeCatalogDefinition> {
    val orderedDefinitions = definitions.sortedBy { definition ->
        snapshot.preferences[definition.key]?.order ?: Int.MAX_VALUE
    }
    val (priority, remainder) = orderedDefinitions.partition { definition ->
        val preference = snapshot.preferences[definition.key]
        if (preference == null) {
            true
        } else {
            preference.enabled || (snapshot.heroEnabled && preference.heroSourceEnabled)
        }
    }
    return priority + remainder
}

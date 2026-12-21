package com.nuvio.app.features.home

import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.collection.Collection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ManageHomeCatalogs(
    private val dispatcher: CoroutineDispatcher,
    private val load: () -> HomePreferences?,
    private val save: (HomePreferences) -> Unit,
    private val enabledAddons: () -> List<ManagedAddon>,
    private val collections: () -> List<Collection>,
    private val locale: () -> String,
    private val revision: () -> Int,
    private val buildCatalogs: (List<ManagedAddon>) -> List<HomeCatalogDefinition>,
    private val isServerKey: (String) -> Boolean,
    private val folderCount: (Int) -> String,
    private val refresh: () -> Unit,
    private val push: () -> Unit,
) {
    val HERO_SOURCE_SELECTION_LIMIT = 2

    private val _uiState = MutableStateFlow(HomeCatalogSettingsUiState())
    val uiState: StateFlow<HomeCatalogSettingsUiState> = _uiState.asStateFlow()

    private val emptySnapshot = HomeCatalogSettingsSnapshot(
        heroEnabled = true,
        showCatalogType = true,
        hideUnreleasedContent = false,
        preferences = emptyMap(),
    )
    private val snapshotRef = MutableStateFlow(emptySnapshot)
    private val syncMutex = Mutex()
    private var hasLoaded = false
    private var lastPersistedPayload: HomePreferences? = null
    private var definitions: List<HomeCatalogDefinition> = emptyList()
    private var collectionDefinitions: List<CollectionCatalogDefinition> = emptyList()
    private var lastCatalogSync: CatalogSyncInput? = null
    private var lastCollectionSync: Pair<List<Collection>, String>? = null
    private val preferencesRef = MutableStateFlow<Map<String, HomeRowPreference>>(emptyMap())
    private var preferences: Map<String, HomeRowPreference>
        get() = preferencesRef.value
        set(value) {
            preferencesRef.value = value
        }
    private var heroEnabled = true
    private var showCatalogType = true
    private var hideUnreleasedContent = false
    private var followAddonsOrder = false

    fun onProfileChanged() {
        hasLoaded = false
        preferences = emptyMap()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        followAddonsOrder = false
        definitions = emptyList()
        collectionDefinitions = emptyList()
        snapshotRef.value = emptySnapshot
        lastPersistedPayload = null
        lastCatalogSync = null
        lastCollectionSync = null
        _uiState.value = HomeCatalogSettingsUiState()
    }

    fun clearLocalState() {
        hasLoaded = false
        definitions = emptyList()
        collectionDefinitions = emptyList()
        lastCatalogSync = null
        lastCollectionSync = null
        preferences = emptyMap()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        followAddonsOrder = false
        snapshotRef.value = emptySnapshot
        lastPersistedPayload = null
        _uiState.value = HomeCatalogSettingsUiState()
    }

    suspend fun syncCatalogs(
        addons: List<ManagedAddon>,
        catalogDefinitions: List<HomeCatalogDefinition>? = null,
    ) = withContext(dispatcher) {
        syncMutex.withLock {
            syncCatalogsInternal(addons, catalogDefinitions)
        }
    }

    private fun syncCatalogsInternal(
        addons: List<ManagedAddon>,
        catalogDefinitions: List<HomeCatalogDefinition>?,
    ) {
        ensureLoaded()
        val collections = collections()
        val syncInput = CatalogSyncInput(addons, collections, locale(), revision())
        if (lastCatalogSync == syncInput) return
        definitions = catalogDefinitions ?: buildCatalogs(addons)
        collectionDefinitions = buildCollectionDefinitions(collections, folderCount)
        lastCatalogSync = syncInput
        lastCollectionSync = lastCollectionSync?.takeIf {
            it.first == collections && it.second == syncInput.locale
        }
        if (definitions.isEmpty() && collectionDefinitions.isEmpty()) {
            publish()
            return
        }
        normalizePreferences()
        enforcePinnedCollectionsAtTop()
        publish()
        persist()
    }

    suspend fun syncCollections(
        collections: List<Collection>,
        addons: List<ManagedAddon> = enabledAddons(),
    ) = withContext(dispatcher) {
        syncMutex.withLock {
            syncCollectionsInternal(collections = collections, addons = addons)
        }
    }

    private fun syncCollectionsInternal(
        collections: List<Collection>,
        addons: List<ManagedAddon>,
    ) {
        ensureLoaded()
        val syncInput = collections to locale()
        if (lastCollectionSync == syncInput) return
        if (definitions.isEmpty()) definitions = buildCatalogs(addons)
        collectionDefinitions = buildCollectionDefinitions(collections, folderCount)
        lastCatalogSync = lastCatalogSync?.takeIf {
            it.collections == collections && it.locale == syncInput.second
        }
        lastCollectionSync = syncInput
        normalizePreferences()
        enforcePinnedCollectionsAtTop()
        publish()
        persist()
        refresh()
    }

    fun snapshot(): HomeCatalogSettingsSnapshot {
        ensureLoaded()
        return snapshotRef.value
    }

    fun setHeroEnabled(enabled: Boolean) {
        ensureLoaded()
        if (heroEnabled == enabled) return
        heroEnabled = enabled
        publish()
        persist()
        refresh()
    }

    fun setShowCatalogType(enabled: Boolean) {
        ensureLoaded()
        if (showCatalogType == enabled) return
        showCatalogType = enabled
        publish()
        persist()
        refresh()
        push()
    }

    fun setHideUnreleasedContent(enabled: Boolean) {
        ensureLoaded()
        if (hideUnreleasedContent == enabled) return
        hideUnreleasedContent = enabled
        publish()
        persist()
        refresh()
        push()
    }

    fun setFollowAddonsOrder(enabled: Boolean) {
        ensureLoaded()
        if (followAddonsOrder == enabled) return
        followAddonsOrder = enabled
        publish()
        persist()
        refresh()
    }

    fun setHeroSourceEnabled(key: String, enabled: Boolean) {
        updatePreference(key, pushRemote = false) { preference ->
            if (!enabled) {
                preference.copy(heroSourceEnabled = false)
            } else if (selectedHeroSourceCount(excludingKey = key) >= HERO_SOURCE_SELECTION_LIMIT) {
                preference
            } else {
                preference.copy(heroSourceEnabled = true)
            }
        }
    }

    fun setEnabled(key: String, enabled: Boolean) {
        updatePreference(key) { preference ->
            preference.copy(enabled = enabled)
        }
    }

    fun setCustomTitle(key: String, title: String) {
        updatePreference(key) { preference ->
            preference.copy(customTitle = title)
        }
    }

    fun resetToDefaults() {
        ensureLoaded()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        followAddonsOrder = false
        preferences = emptyMap()
        normalizePreferences()
        publish()
        persist()
        refresh()
        push()
    }

    fun moveUp(key: String) {
        move(key = key, direction = -1)
    }

    fun moveDown(key: String) {
        move(key = key, direction = 1)
    }

    fun moveByIndex(fromIndex: Int, toIndex: Int) {
        ensureLoaded()
        moveInEffectiveOrder(effectiveOrderedKeys(), fromIndex, toIndex)
    }

    fun moveByKey(fromKey: String, toKey: String): Boolean {
        ensureLoaded()
        val allKeys = effectiveOrderedKeys()
        return moveInEffectiveOrder(allKeys, allKeys.indexOf(fromKey), allKeys.indexOf(toKey))
    }

    private fun moveInEffectiveOrder(allKeys: List<String>, fromIndex: Int, toIndex: Int): Boolean {
        if (allKeys.isEmpty()) return false
        if (fromIndex !in allKeys.indices || toIndex !in allKeys.indices) return false
        if (fromIndex == toIndex) return false
        val pinnedKeys = pinnedCollectionKeys()
        if (allKeys[fromIndex] in pinnedKeys || allKeys[toIndex] in pinnedKeys) return false
        val orderedKeys = if (followAddonsOrder) {
            dragCollectionOverAddonBlock(
                order = allKeys,
                key = allKeys[fromIndex],
                targetKey = allKeys[toIndex],
                collectionKeys = collectionDefinitions.mapTo(mutableSetOf()) { it.key },
                pinnedKeys = pinnedKeys,
                ownerOf = catalogOwnerOf(),
            ) ?: return false
        } else {
            allKeys.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
        val updatedPreferences = preferences.toMutableMap()
        orderedKeys.forEachIndexed { index, itemKey ->
            val current = updatedPreferences[itemKey] ?: return@forEachIndexed
            updatedPreferences[itemKey] = current.copy(order = index)
        }
        preferences = updatedPreferences
        publish()
        persist()
        refresh()
        push()
        return true
    }

    private fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true

        val stored = load() ?: return
        lastPersistedPayload = stored
        heroEnabled = stored.heroEnabled
        showCatalogType = stored.showCatalogType
        hideUnreleasedContent = stored.hideUnreleasedContent
        followAddonsOrder = stored.followAddonsOrder
        preferences = stored.items.associateBy { it.key }
        publish()
    }

    private fun normalizePreferences() {
        val current = preferences
        data class UnifiedEntry(val key: String, val isCollection: Boolean)
        val catalogEntries = definitions.map { UnifiedEntry(it.key, false) }
        val collectionEntries = collectionDefinitions.map { UnifiedEntry(it.key, true) }
        val allEntries = catalogEntries + collectionEntries
        val knownKeys = allEntries.mapTo(linkedSetOf(), UnifiedEntry::key)
        var nextOrder = (current.values.maxOfOrNull(HomeRowPreference::order) ?: -1) + 1

        val orderedEntries = allEntries.mapIndexed { defaultIndex, entry ->
            Triple(
                entry,
                current[entry.key]?.order ?: (nextOrder + defaultIndex),
                defaultIndex,
            )
        }.sortedWith(
            compareBy<Triple<UnifiedEntry, Int, Int>>(
                { it.second },
                { it.third },
            ),
        ).map { it.first }

        val normalized = current
            .filterKeys { it !in knownKeys }
            .toMutableMap()
        var enabledHeroSourceCount = 0
        orderedEntries.forEach { entry ->
            val stored = current[entry.key]
            val heroSourceEnabled = if (entry.isCollection) {
                false
            } else {
                (stored?.heroSourceEnabled ?: true) &&
                    enabledHeroSourceCount < HERO_SOURCE_SELECTION_LIMIT
            }
            if (heroSourceEnabled) {
                enabledHeroSourceCount += 1
            }
            normalized[entry.key] = HomeRowPreference(
                key = entry.key,
                customTitle = stored?.customTitle.orEmpty(),
                enabled = stored?.enabled ?: true,
                heroSourceEnabled = heroSourceEnabled,
                order = stored?.order ?: nextOrder++,
            )
        }
        preferences = normalized.toMap()
    }

    private fun publish() {
        val effectiveOrder = effectiveOrderIndex()
        snapshotRef.value = HomeCatalogSettingsSnapshot(
            heroEnabled = heroEnabled,
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            preferences = preferences.mapValues { (key, value) ->
                HomeCatalogPreference(
                    customTitle = value.customTitle,
                    enabled = value.enabled,
                    heroSourceEnabled = value.heroSourceEnabled,
                    order = effectiveOrder[key] ?: value.order,
                )
            },
        )
        val catalogItems = definitions
            .map { definition ->
                val preference = preferences[definition.key]
                HomeCatalogSettingsItem(
                    key = definition.key,
                    defaultTitle = definition.defaultTitle,
                    addonName = definition.addonName,
                    customTitle = preference?.customTitle.orEmpty(),
                    enabled = preference?.enabled ?: true,
                    heroSourceEnabled = preference?.heroSourceEnabled ?: true,
                    order = effectiveOrder[definition.key] ?: preference?.order ?: 0,
                    canReorder = !followAddonsOrder,
                    addonKey = definition.addonKey(),
                )
            }

        val collectionItems = collectionDefinitions.map { colDef ->
            val preference = preferences[colDef.key]
            HomeCatalogSettingsItem(
                key = colDef.key,
                defaultTitle = colDef.title,
                addonName = colDef.subtitle,
                customTitle = preference?.customTitle.orEmpty(),
                enabled = preference?.enabled ?: true,
                heroSourceEnabled = false,
                order = effectiveOrder[colDef.key] ?: preference?.order ?: 0,
                isCollection = true,
                collectionId = colDef.collectionId,
                isPinnedToTop = colDef.isPinnedToTop,
            )
        }

        val items = (catalogItems + collectionItems)
            .sortedBy { it.order }

        val nextState = HomeCatalogSettingsUiState(
            heroEnabled = heroEnabled,
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            followAddonsOrder = followAddonsOrder,
            items = items,
        )
        if (_uiState.value != nextState) _uiState.value = nextState
    }

    private fun persist() {
        val payload = HomePreferences(
            heroEnabled = heroEnabled,
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            followAddonsOrder = followAddonsOrder,
            items = preferences.values.sortedBy { it.order },
        )
        if (payload == lastPersistedPayload) return
        save(payload)
        lastPersistedPayload = payload
    }

    private fun updatePreference(
        key: String,
        pushRemote: Boolean = true,
        transform: (HomeRowPreference) -> HomeRowPreference,
    ) {
        ensureLoaded()
        val current = preferences[key] ?: defaultPreferenceForMissingKey(key) ?: return
        val updated = transform(current)
        if (updated == current) return
        preferences = preferences + (key to updated)
        publish()
        persist()
        refresh()
        if (pushRemote) {
            push()
        }
    }

    private fun selectedHeroSourceCount(excludingKey: String? = null): Int {
        val catalogKeys = definitions.mapTo(mutableSetOf()) { it.key }
        return preferences.count { (itemKey, preference) ->
            itemKey != excludingKey && itemKey in catalogKeys && preference.heroSourceEnabled
        }
    }

    private fun move(
        key: String,
        direction: Int,
    ) {
        ensureLoaded()
        val allKeys = effectiveOrderedKeys()
        if (allKeys.isEmpty()) return

        val orderedKeys = if (followAddonsOrder) {
            moveCollectionInAddonsOrder(allKeys, key, direction) ?: return
        } else {
            val currentIndex = allKeys.indexOf(key)
            if (currentIndex == -1) return

            val targetIndex = currentIndex + direction
            if (targetIndex !in allKeys.indices) return

            allKeys.toMutableList().apply { add(targetIndex, removeAt(currentIndex)) }
        }

        val updatedPreferences = preferences.toMutableMap()
        orderedKeys.forEachIndexed { index, itemKey ->
            val current = updatedPreferences[itemKey] ?: return@forEachIndexed
            updatedPreferences[itemKey] = current.copy(order = index)
        }
        preferences = updatedPreferences

        publish()
        persist()
        refresh()
        push()
    }

    fun exportToSyncPayload(): SyncHomeCatalogPayload {
        ensureLoaded()
        val catalogDefinitionsByKey = definitions.associateBy { it.key }
        val collectionDefinitionsByKey = collectionDefinitions.associateBy { it.key }
        val items = preferences.values.filterNot { isServerKey(it.key) }.sortedBy { it.order }.map { pref ->
            val catalogDefinition = catalogDefinitionsByKey[pref.key]
            val collectionDefinition = collectionDefinitionsByKey[pref.key]
            val isCollection = collectionDefinition != null || pref.key.startsWith("collection_")
            if (isCollection) {
                SyncCatalogItem(
                    addonId = "",
                    type = "",
                    catalogId = "",
                    enabled = pref.enabled,
                    order = pref.order,
                    customTitle = pref.customTitle,
                    isCollection = true,
                    collectionId = collectionDefinition?.collectionId ?: pref.key.removePrefix("collection_"),
                    key = pref.key,
                )
            } else {
                val legacyParts = pref.key.split(':', limit = 3)
                SyncCatalogItem(
                    addonId = catalogDefinition?.addonIdForSync() ?: legacyParts.getOrElse(0) { "" },
                    type = catalogDefinition?.type ?: legacyParts.getOrElse(1) { "" },
                    catalogId = catalogDefinition?.catalogId ?: legacyParts.getOrElse(2) { "" },
                    enabled = pref.enabled,
                    order = pref.order,
                    customTitle = pref.customTitle,
                    isCollection = false,
                    key = pref.key,
                )
            }
        }
        return SyncHomeCatalogPayload(
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            items = items,
        )
    }

    fun applyFromRemote(payload: SyncHomeCatalogPayload) {
        ensureLoaded()
        showCatalogType = payload.showCatalogType
        hideUnreleasedContent = payload.hideUnreleasedContent
        if (payload.items.isNotEmpty()) {
            val existingHeroState = preferences.mapValues { it.value.heroSourceEnabled }
            val remotePreferences = payload.items.associate { item ->
                val key = item.preferenceKey()
                key to HomeRowPreference(
                    key = key,
                    customTitle = item.customTitle,
                    enabled = item.enabled,
                    heroSourceEnabled = existingHeroState[key] ?: true,
                    order = item.order,
                )
            }
            val remoteKeys = remotePreferences.keys
            val knownKeys = knownPreferenceKeys()
            val preservedPreferences = preferences.filterKeys { key ->
                key !in remoteKeys && (key in knownKeys || key.requiresExplicitSyncKey())
            }
            preferences = preservedPreferences + remotePreferences
            normalizePreferences()
        }
        hasLoaded = true
        publish()
        persist()
        refresh()
    }

    private fun allOrderedKeys(): List<String> {
        val catalogKeys = definitions.map { it.key }
        val collectionKeys = collectionDefinitions.map { it.key }
        return (catalogKeys + collectionKeys)
            .sortedBy { key -> preferences[key]?.order ?: Int.MAX_VALUE }
    }

    private fun pinnedCollectionKeys(): Set<String> =
        collectionDefinitions
            .asSequence()
            .filter { it.isPinnedToTop }
            .map { it.key }
            .toSet()

    private fun catalogOwnerOf(): (String) -> String? {
        val owners = definitions.associate { it.key to it.addonKey() }
        return owners::get
    }

    private fun effectiveOrderedKeys(): List<String> {
        val orderedKeys = allOrderedKeys()
        if (!followAddonsOrder) return orderedKeys
        val pinnedKeys = pinnedCollectionKeys()
        return orderedKeys.filter { it in pinnedKeys } + followAddonsOrderKeys(
            addonKeys = definitions.map { it.key },
            collectionKeys = collectionDefinitions.map { it.key }.filterNot { it in pinnedKeys },
            referenceOrderKeys = orderedKeys.filterNot { it in pinnedKeys },
            ownerOf = catalogOwnerOf(),
        )
    }

    private fun effectiveOrderIndex(): Map<String, Int> {
        if (!followAddonsOrder) return emptyMap()
        return effectiveOrderedKeys().withIndex().associate { (index, key) -> key to index }
    }

    private fun moveCollectionInAddonsOrder(
        orderedKeys: List<String>,
        key: String,
        direction: Int,
    ): List<String>? =
        moveCollectionAcrossAddonBlock(
            order = orderedKeys,
            key = key,
            direction = direction,
            collectionKeys = collectionDefinitions.mapTo(mutableSetOf()) { it.key },
            pinnedKeys = pinnedCollectionKeys(),
            ownerOf = catalogOwnerOf(),
        )

    private fun enforcePinnedCollectionsAtTop() {
        val orderedKeys = allOrderedKeys()
        if (orderedKeys.isEmpty()) return

        val pinnedCollectionKeys = pinnedCollectionKeys()
        if (pinnedCollectionKeys.isEmpty()) return

        val pinnedKeys = orderedKeys.filter { it in pinnedCollectionKeys }
        if (pinnedKeys.isEmpty()) return

        val nonPinnedKeys = orderedKeys.filterNot { it in pinnedCollectionKeys }
        val reorderedKeys = pinnedKeys + nonPinnedKeys
        if (reorderedKeys == orderedKeys) return

        val updatedPreferences = preferences.toMutableMap()
        reorderedKeys.forEachIndexed { index, itemKey ->
            val current = updatedPreferences[itemKey] ?: return@forEachIndexed
            updatedPreferences[itemKey] = current.copy(order = index)
        }
        preferences = updatedPreferences
    }

    private fun defaultPreferenceForMissingKey(key: String): HomeRowPreference? {
        val isCollection = collectionDefinitions.any { it.key == key }
        val isCatalog = definitions.any { it.key == key }
        if (!isCollection && !isCatalog) return null

        return HomeRowPreference(
            key = key,
            enabled = true,
            heroSourceEnabled = isCatalog &&
                selectedHeroSourceCount(excludingKey = key) < HERO_SOURCE_SELECTION_LIMIT,
            order = _uiState.value.items.firstOrNull { it.key == key }?.order
                ?: ((preferences.values.maxOfOrNull { it.order } ?: -1) + 1),
        )
    }

    private fun knownPreferenceKeys(): Set<String> =
        definitions.mapTo(mutableSetOf()) { it.key }.also { keys ->
            keys.addAll(collectionDefinitions.map { it.key })
        }

    private fun HomeCatalogDefinition.addonKey(): String = serverConnectionId ?: manifestUrl

    private fun HomeCatalogDefinition.addonIdForSync(): String {
        val suffix = ":$type:$catalogId"
        return key.removeSuffix(suffix)
    }

    private fun SyncCatalogItem.preferenceKey(): String =
        key.ifBlank {
            if (isCollection) {
                "collection_$collectionId"
            } else {
                "$addonId:$type:$catalogId"
            }
        }

    private fun String.requiresExplicitSyncKey(): Boolean =
        !startsWith("collection_") && count { it == ':' } > 2
}

private data class CatalogSyncInput(
    val addons: List<ManagedAddon>,
    val collections: List<Collection>,
    val locale: String,
    val serverRevision: Int,
)

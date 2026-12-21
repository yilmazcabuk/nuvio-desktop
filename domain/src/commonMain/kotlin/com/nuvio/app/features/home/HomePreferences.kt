package com.nuvio.app.features.home

import com.nuvio.app.features.collection.Collection

data class HomeRowPreference(
    val key: String,
    val customTitle: String = "",
    val enabled: Boolean = true,
    val heroSourceEnabled: Boolean = true,
    val order: Int = 0,
)

data class HomePreferences(
    val heroEnabled: Boolean = true,
    val showCatalogType: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val followAddonsOrder: Boolean = false,
    val items: List<HomeRowPreference> = emptyList(),
)

data class SyncCatalogItem(
    val addonId: String,
    val type: String,
    val catalogId: String,
    val enabled: Boolean = true,
    val order: Int = 0,
    val customTitle: String = "",
    val isCollection: Boolean = false,
    val collectionId: String = "",
    val key: String = "",
)

data class SyncHomeCatalogPayload(
    val showCatalogType: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val items: List<SyncCatalogItem> = emptyList(),
)

data class CollectionCatalogDefinition(
    val key: String,
    val collectionId: String,
    val title: String,
    val subtitle: String,
    val isPinnedToTop: Boolean,
)

fun visibleCollectionsWithUniqueIds(collections: List<Collection>): List<Collection> =
    collections
        .filter { collection -> collection.folders.isNotEmpty() }
        .distinctBy(Collection::id)

fun buildCollectionDefinitions(collections: List<Collection>, folderCount: (Int) -> String): List<CollectionCatalogDefinition> =
    visibleCollectionsWithUniqueIds(collections).map { collection ->
        CollectionCatalogDefinition(
            key = "collection_${collection.id}",
            collectionId = collection.id,
            title = collection.title,
            subtitle = folderCount(collection.folders.size),
            isPinnedToTop = collection.pinToTop,
        )
    }

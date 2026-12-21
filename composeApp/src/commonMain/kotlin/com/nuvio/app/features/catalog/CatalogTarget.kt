package com.nuvio.app.features.catalog

import kotlinx.serialization.Serializable

@Serializable
enum class CatalogTargetKind {
    ADDON,
    LIBRARY,
    COLLECTION_SOURCE,
}

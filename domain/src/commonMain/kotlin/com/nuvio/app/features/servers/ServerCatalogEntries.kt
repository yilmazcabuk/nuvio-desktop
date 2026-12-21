package com.nuvio.app.features.servers

import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.supportsResource
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.MetaPreview

fun ServerTitle.catalogPreview(manifests: List<AddonManifest>): MetaPreview {
    if (preview.type == ServerMediaKind.COLLECTION.contentType) return preview
    val ids = externalIds.catalogIds()
    val id = manifests.firstNotNullOfOrNull { manifest ->
        ids.firstOrNull { manifest.supportsResource("meta", preview.type, it) }
    } ?: ids.firstOrNull { it.startsWith("tmdb:") } ?: return preview
    return preview.copy(id = id)
}

data class ServerLibraryRef(
    val connection: ServerConnection,
    val library: ServerLibrary,
) {
    val title: String
        get() = "${connection.name} · ${library.name}"

    val target: CatalogTarget.Server
        get() = CatalogTarget.Server(connection.id, library.id, library.kind.contentType)
}

data class ServerSearchRef(
    val connection: ServerConnection,
    val kind: ServerMediaKind,
)

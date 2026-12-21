package com.nuvio.app.features.search.domain

/** An addon can require parameters that the search or discover request cannot supply. */
data class CatalogParameter(
    val name: String,
    val required: Boolean = false,
    val options: List<String> = emptyList(),
)

fun List<CatalogParameter>.supportsSearch(): Boolean =
    any { it.name == "search" } && none { it.required && it.name != "search" }

fun List<CatalogParameter>.supportsDiscover(): Boolean =
    all { parameter ->
        !parameter.required || when (parameter.name) {
            "genre" -> parameter.options.isNotEmpty()
            "skip" -> true
            else -> false
        }
    }

interface DiscoverCatalog {
    val key: String
    val type: String
    val genreOptions: List<String>
    val genreRequired: Boolean
}

fun DiscoverCatalog.resolveGenreSelection(requestedGenre: String?): String? =
    when {
        requestedGenre != null && requestedGenre in genreOptions -> requestedGenre
        genreRequired -> genreOptions.firstOrNull()
        else -> null
    }

fun <Catalog : DiscoverCatalog> resolveDiscoverCatalog(
    sources: List<Catalog>,
    preferredCatalogKey: String?,
    currentCatalogKey: String?,
): Catalog? =
    sources.firstOrNull { it.key == preferredCatalogKey }
        ?: sources.firstOrNull { it.key == currentCatalogKey }
        ?: sources.firstOrNull()

fun <T> canReuseRequestState(forceRefresh: Boolean, requestKey: T, cachedRequestKey: T?): Boolean =
    !forceRefresh && requestKey == cachedRequestKey

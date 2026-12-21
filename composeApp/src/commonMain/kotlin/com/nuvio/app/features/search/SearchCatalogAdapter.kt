package com.nuvio.app.features.search

import co.touchlab.kermit.Logger
import com.nuvio.app.core.i18n.localizedMediaTypeLabel
import com.nuvio.app.core.poster.CustomPosterScreen
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.addons.AddonCatalog
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.displayTitle
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.addons.firstEnabledManifestError
import com.nuvio.app.features.addons.hasPendingEnabledManifests
import com.nuvio.app.features.catalog.CATALOG_PAGE_SIZE
import com.nuvio.app.features.catalog.CatalogPage
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.catalog.fetchCatalogPage
import com.nuvio.app.features.catalog.mergeCatalogItems
import com.nuvio.app.features.catalog.nextCatalogPaginationState
import com.nuvio.app.features.catalog.supportsPagination
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.filterReleasedItems
import com.nuvio.app.features.search.application.CatalogSources
import com.nuvio.app.features.search.application.DiscoverFeed
import com.nuvio.app.features.search.application.DiscoverPage
import com.nuvio.app.features.search.application.SearchCatalog
import com.nuvio.app.features.search.domain.CatalogParameter
import com.nuvio.app.features.search.domain.supportsDiscover
import com.nuvio.app.features.search.domain.supportsSearch
import com.nuvio.app.features.servers.ServerCatalog
import com.nuvio.app.features.servers.ServerMediaKind
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CancellationException
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.discover_catalog_context
import nuvio.composeapp.generated.resources.search_error_no_results_for_catalog
import org.jetbrains.compose.resources.getString

/** Maps installed addon manifests and selected server libraries into searchable sources. */
internal class SearchCatalogAdapter(addons: List<ManagedAddon>) {
    private val enabled = addons.enabledAddons()
    private val active = enabled.filter { it.manifest != null }

    fun searches(): CatalogSources<SearchCatalog<HomeCatalogSection>> {
        val targets = ServerCatalog.searchTargets()
        val addonCatalogs = active.flatMap { addon ->
            requireNotNull(addon.manifest).catalogs.filter { it.parameters().supportsSearch() }.map { catalog ->
                val key = "${addon.manifestUrl}:${catalog.type}:${catalog.id}"
                SearchCatalog(key) { query, forceRefresh -> addon.searchSection(catalog, query, forceRefresh) }
            }
        }
        val servers = targets.map { ref ->
            val libraries = ref.connection.selectedLibraries(ref.kind).joinToString(",") { it.id }
            val key = "server:${ref.connection.id}:${ref.kind.contentType}:$libraries"
            SearchCatalog(key) { query, _ ->
                ServerCatalog.searchSection(ref, query).also { section ->
                    require(section.items.isNotEmpty()) {
                        getString(Res.string.search_error_no_results_for_catalog, section.title)
                    }
                }
            }
        }
        return sources(addonCatalogs + servers, targets.isNotEmpty())
    }

    fun discover(): CatalogSources<DiscoverCatalogOption> {
        val libraries = ServerCatalog.titleLibraries()
        val addonCatalogs = active.flatMap { addon ->
            val manifest = requireNotNull(addon.manifest)
            manifest.catalogs.filter { it.parameters().supportsDiscover() }.map { catalog ->
                val genre = catalog.extra.firstOrNull { it.name == "genre" }
                DiscoverCatalogOption(
                    key = "${manifest.id}:${catalog.type}:${catalog.id}",
                    addonName = addon.displayTitle,
                    manifestUrl = addon.manifestUrl,
                    type = catalog.type,
                    catalogId = catalog.id,
                    catalogName = catalog.name,
                    genreOptions = genre?.options.orEmpty(),
                    genreRequired = genre?.isRequired == true,
                    supportsPagination = catalog.supportsPagination(),
                )
            }
        }
        val servers = libraries.filter { it.library.kind != ServerMediaKind.MIXED }.map { ref ->
            DiscoverCatalogOption(
                key = ref.target.let { "server:${it.connectionId}:${it.libraryId}" },
                addonName = ServerRepository.sourceLabel(ref.connection),
                manifestUrl = "",
                type = ref.library.kind.contentType,
                catalogId = ref.library.id,
                catalogName = ref.title,
                supportsPagination = true,
                server = ref.target,
            )
        }
        return sources(addonCatalogs + servers, libraries.isNotEmpty())
    }

    private fun <T> sources(catalogs: List<T>, hasServers: Boolean): CatalogSources<T> {
        val hasSources = active.isNotEmpty() || hasServers
        return CatalogSources(
            catalogs = catalogs,
            hasActiveSources = hasSources,
            hasPendingManifests = enabled.hasPendingEnabledManifests(),
            manifestError = if (hasSources) null else enabled.firstEnabledManifestError(),
            hideUnreleasedContent = hasSources && HomeCatalogSettingsRepository.snapshot().hideUnreleasedContent,
        )
    }
}

private fun AddonCatalog.parameters() = extra.map { CatalogParameter(it.name, it.isRequired, it.options) }

private suspend fun ManagedAddon.searchSection(
    catalog: AddonCatalog,
    query: String,
    forceRefresh: Boolean,
): HomeCatalogSection {
    val source = requireNotNull(manifest)
    val page = fetchCatalogPage(
        manifestUrl = source.transportUrl,
        type = catalog.type,
        catalogId = catalog.id,
        search = query,
        forceRefresh = forceRefresh,
    ).withUnreleasedFilter()
    val items = page.items.withSearchPosters()
    require(items.isNotEmpty()) {
        getString(Res.string.search_error_no_results_for_catalog, catalog.name)
    }
    val supportsPagination = catalog.supportsPagination()
    return HomeCatalogSection(
        key = "${source.id}:search:${catalog.type}:${catalog.id}:${query.lowercase()}",
        title = getString(Res.string.discover_catalog_context, catalog.name, localizedMediaTypeLabel(catalog.type)),
        subtitle = displayTitle,
        addonName = displayTitle,
        target = CatalogTarget.Addon(
            manifestUrl = source.transportUrl,
            contentType = catalog.type,
            catalogId = catalog.id,
            supportsPagination = supportsPagination,
        ),
        items = items,
        availableItemCount = page.rawItemCount,
        hasMore = supportsPagination && page.nextSkip != null,
    )
}

internal object DiscoverCatalogFeed : DiscoverFeed<DiscoverCatalogOption, MetaPreview> {
    private val log = Logger.withTag("DiscoverCatalogFeed")

    override suspend fun load(
        catalog: DiscoverCatalogOption,
        genre: String?,
        previous: DiscoverPage<MetaPreview>?,
        forceRefresh: Boolean,
    ): DiscoverPage<MetaPreview> {
        val skip = previous?.nextSkip ?: 0
        val page = try {
            val server = catalog.server
            if (server != null) {
                ServerCatalog.page(server, skip = skip)
            } else {
                fetchCatalogPage(
                    manifestUrl = catalog.manifestUrl,
                    type = catalog.type,
                    catalogId = catalog.catalogId,
                    genre = genre,
                    skip = skip.takeIf { it > 0 },
                    forceRefresh = forceRefresh,
                )
            }.withUnreleasedFilter()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            log.e(failure) { "Discover request failed catalog=${catalog.key} skip=$skip" }
            throw failure
        }
        val merged = if (previous == null) page.items else mergeCatalogItems(previous.items, page.items)
        val pagination = nextCatalogPaginationState(
            supportsPagination = catalog.supportsPagination || page.rawItemCount >= CATALOG_PAGE_SIZE,
            requestedSkip = skip,
            page = page,
            loadedNewItems = previous == null || merged.size > previous.items.size,
            consecutiveDuplicatePages = previous?.consecutiveDuplicatePages ?: 0,
        )
        log.d { "Discover catalog=${catalog.key} returned=${page.items.size} nextSkip=${pagination.nextSkip}" }
        return DiscoverPage(
            items = merged.withSearchPosters(),
            nextSkip = pagination.nextSkip,
            consecutiveDuplicatePages = pagination.consecutiveDuplicatePages,
        )
    }
}

private fun List<MetaPreview>.withSearchPosters(): List<MetaPreview> {
    CustomPosterUrlRepository.ensureLoaded()
    return withCustomPosterUrls(CustomPosterUrlRepository.patternForScreen(CustomPosterScreen.SEARCH))
}

private fun CatalogPage.withUnreleasedFilter(): CatalogPage {
    if (!HomeCatalogSettingsRepository.snapshot().hideUnreleasedContent) return this
    val filteredItems = items.filterReleasedItems(CurrentDateProvider.todayIsoDate())
    return if (filteredItems.size == items.size) this else copy(items = filteredItems)
}

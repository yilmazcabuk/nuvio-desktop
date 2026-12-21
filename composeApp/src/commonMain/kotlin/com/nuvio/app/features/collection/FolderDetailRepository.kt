package com.nuvio.app.features.collection

import co.touchlab.kermit.Logger
import com.nuvio.app.core.i18n.localizedMediaTypeLabel
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.catalog.AppCatalogPages
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.filterReleasedItems
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.collections_folder_addon_not_found
import nuvio.composeapp.generated.resources.collections_folder_trakt_movie_list
import nuvio.composeapp.generated.resources.collections_folder_trakt_series_list
import nuvio.composeapp.generated.resources.collections_tab_all
import nuvio.composeapp.generated.resources.home_catalog_default_title
import org.jetbrains.compose.resources.getString

private val folderLog = Logger.withTag("FolderDetailRepository")

val FolderDetailRepository: LoadCollectionFolder = LoadCollectionFolder(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    catalogPages = AppCatalogPages,
    collection = CollectionRepository::getCollection,
    addons = { AddonRepository.uiState.value.addons },
    settings = HomeCatalogSettingsRepository::snapshot,
    allLabel = { runBlocking { getString(Res.string.collections_tab_all) } },
    traktLabel = { mediaType ->
        runBlocking {
            getString(
                if (mediaType == TmdbCollectionMediaType.TV) {
                    Res.string.collections_folder_trakt_series_list
                } else {
                    Res.string.collections_folder_trakt_movie_list
                },
            )
        }
    },
    typeLabel = ::localizedMediaTypeLabel,
    formatTitle = { name, type -> runBlocking { getString(Res.string.home_catalog_default_title, name, type) } },
    addonNotFound = { id -> runBlocking { getString(Res.string.collections_folder_addon_not_found, id) } },
    applyPosters = { items ->
        val repo = com.nuvio.app.core.poster.CustomPosterUrlRepository
        repo.ensureLoaded()
        items.withCustomPosterUrls(repo.patternForScreen(com.nuvio.app.core.poster.CustomPosterScreen.COLLECTIONS))
    },
    filterReleased = { items -> items.filterReleasedItems(CurrentDateProvider.todayIsoDate()) },
    report = { error, id -> folderLog.e(error) { "Failed to load source $id" } },
)

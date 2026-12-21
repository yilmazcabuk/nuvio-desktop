package com.nuvio.app.features.catalog

import com.nuvio.app.core.poster.CustomPosterScreen
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.filterReleasedItems
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.servers.serverMessage
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

val CatalogRepository: BrowseCatalog = BrowseCatalog(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    pages = AppCatalogPages,
    collection = { id ->
        CollectionRepository.initialize()
        CollectionRepository.getCollection(id)
    },
    library = { target ->
        LibraryRepository.ensureLoaded()
        LibraryRepository.uiState.libraryCatalogStates(target, LibraryRepository.uiState.libraryCatalogOrders(target))
    },
    hideUnreleased = { HomeCatalogSettingsRepository.snapshot().hideUnreleasedContent },
    filterReleased = { items -> items.filterReleasedItems(CurrentDateProvider.todayIsoDate()) },
    posters = { target, items ->
        CustomPosterUrlRepository.ensureLoaded()
        val screen = when (target) {
            is CatalogTarget.Library -> CustomPosterScreen.LIBRARY
            is CatalogTarget.CollectionSource -> CustomPosterScreen.COLLECTIONS
            else -> CustomPosterScreen.HOME
        }
        items.withCustomPosterUrls(CustomPosterUrlRepository.patternForScreen(screen))
    },
    loadError = { error -> error?.serverMessage() ?: error?.message ?: getString(Res.string.catalog_load_failed) },
)

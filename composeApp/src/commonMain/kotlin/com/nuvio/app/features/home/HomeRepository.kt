package com.nuvio.app.features.home

import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.poster.reapplyCustomPosterUrls
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.catalog.AppCatalogPages
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.isDesktop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

val HomeRepository: LoadHome = LoadHome(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    catalog = AppCatalogPages,
    settings = { HomeCatalogSettingsRepository.snapshot() },
    collections = { CollectionRepository.collections.value },
    addons = { AddonRepository.uiState.value.addons },
    buildDefinitions = ::buildHomeCatalogDefinitions,
    isDesktop = isDesktop,
    today = CurrentDateProvider::todayIsoDate,
    posterPattern = {
        CustomPosterUrlRepository.ensureLoaded()
        CustomPosterUrlRepository.patternForScreen(com.nuvio.app.core.poster.CustomPosterScreen.HOME)
    },
    withPosters = { items, pattern -> items.withCustomPosterUrls(pattern) },
    reapplyPosters = { items, pattern -> items.reapplyCustomPosterUrls(pattern) },
    filterReleased = { items, today -> items.filterReleasedItems(today) },
)

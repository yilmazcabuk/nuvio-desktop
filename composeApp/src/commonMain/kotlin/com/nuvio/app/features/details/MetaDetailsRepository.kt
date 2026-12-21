package com.nuvio.app.features.details

import co.touchlab.kermit.Logger
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.filterReleasedItems
import com.nuvio.app.features.mdblist.MdbListMetadataService
import com.nuvio.app.features.mdblist.MdbListSettings
import com.nuvio.app.features.mdblist.MdbListSettingsRepository
import com.nuvio.app.features.servers.ServerCatalog
import com.nuvio.app.features.servers.ServerUserStateProjection
import com.nuvio.app.features.servers.message
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.trakt.MoreLikeThisSourcePreference
import com.nuvio.app.features.trakt.TraktAuthRepository
import com.nuvio.app.features.trakt.TraktConnectionMode
import com.nuvio.app.features.trakt.TraktRelatedRepository
import com.nuvio.app.features.trakt.shouldUseTraktMoreLikeThis
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private val log = Logger.withTag("MetaDetailsRepo")

val MetaDetailsRepository: LoadMetadata<MdbListSettings> = LoadMetadata(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    worker = Dispatchers.Default,
    ratings = MdbListSettingsRepository::snapshot,
    fingerprint = ::buildMetaScreenSettingsFingerprint,
    needsRatings = MdbListMetadataService::shouldFetchForMeta,
    enrichRatings = MdbListMetadataService::enrichMeta,
    serverDetails = { ref -> ServerCatalog.details(ref) },
    importWatchState = { ServerUserStateProjection.apply(it) },
    addons = {
        AddonRepository.initialize()
        AddonRepository.uiState
    },
    addonDetails = ::addonDetails,
    toImdb = { id, type -> TmdbService.tmdbToImdb(tmdbId = id, mediaType = type) },
    enrichTmdb = { meta, id ->
        TmdbMetadataService.enrichMeta(meta = meta, fallbackItemId = id, settings = TmdbSettingsRepository.snapshot())
    },
    fallbackTmdb = { type, id ->
        TmdbMetadataService.fetchStandaloneMeta(type = type, id = id, settings = TmdbSettingsRepository.snapshot())
    },
    relatedOptions = ::relatedOptions,
    simklRelated = { meta, id, type ->
        com.nuvio.app.features.simkl.SimklRelatedRepository.getRelated(meta = meta, fallbackItemId = id, fallbackItemType = type)
    },
    traktRelated = { meta, id, type -> TraktRelatedRepository.getRelated(meta, id, type) },
    display = { it.withUnreleasedFilter() },
    noProvider = { getString(Res.string.details_no_addon_meta) },
    loadFailed = { getString(Res.string.details_load_failed_all_addons) },
    serverError = { getString(it.message()) },
    warn = { message -> log.w { message } },
)

private suspend fun addonDetails(manifest: AddonManifest, type: String, id: String): MetaDetails {
    TmdbSettingsRepository.ensureLoaded()
    val url = buildAddonResourceUrl(manifestUrl = manifest.transportUrl, resource = "meta", type = type, id = id)
    return MetaDetailsParser.parse(fetchAddonResponseText(url))
}

private fun relatedOptions(): RelatedTitleOptions {
    TrackingSettingsRepository.ensureLoaded()
    TraktAuthRepository.ensureLoaded()
    TmdbSettingsRepository.ensureLoaded()
    val source = TrackingSettingsRepository.uiState.value.moreLikeThisSource
    val tmdb = TmdbSettingsRepository.snapshot()
    return RelatedTitleOptions(
        useTrakt = shouldUseTraktMoreLikeThis(TraktAuthRepository.uiState.value.mode == TraktConnectionMode.CONNECTED, source),
        useSimkl = shouldUseSimklMoreLikeThis(source),
        useTmdb = tmdb.enabled && tmdb.useMoreLikeThis,
    )
}

private fun buildMetaScreenSettingsFingerprint(
    settings: MdbListSettings,
): String {
    TrackingSettingsRepository.ensureLoaded()
    TraktAuthRepository.ensureLoaded()
    TmdbSettingsRepository.ensureLoaded()
    val providers = settings.enabledProvidersInPriorityOrder().joinToString(",")
    val trackingSettings = TrackingSettingsRepository.uiState.value
    val traktAuthMode = TraktAuthRepository.uiState.value.mode
    val tmdbSettings = TmdbSettingsRepository.snapshot()
    return buildString {
        append("${settings.enabled}:${settings.apiKey.trim()}:$providers")
        append("|mdblist_account=${settings.accountScope.takeUnless { settings.hasApiKey }}")
        append("|more_like=${trackingSettings.moreLikeThisSource}:$traktAuthMode")
        append("|tmdb=${tmdbSettings.enabled}:${tmdbSettings.useMoreLikeThis}:${tmdbSettings.language}")
    }
}

private fun shouldUseSimklMoreLikeThis(source: MoreLikeThisSourcePreference): Boolean {
    if (source != MoreLikeThisSourcePreference.SIMKL) return false
    com.nuvio.app.features.simkl.SimklAuthRepository.ensureLoaded()
    return com.nuvio.app.features.simkl.SimklAuthRepository.isAuthenticated.value
}

private fun MetaDetails.withUnreleasedFilter(): MetaDetails {
    val posterPattern = com.nuvio.app.core.poster.CustomPosterUrlRepository.let {
        it.ensureLoaded()
        it.patternForScreen(com.nuvio.app.core.poster.CustomPosterScreen.DETAILS)
    }
    val base = withCustomPosterUrls(posterPattern)
    if (!HomeCatalogSettingsRepository.snapshot().hideUnreleasedContent) return base
    val todayIsoDate = CurrentDateProvider.todayIsoDate()
    val releasedMoreLikeThis = base.moreLikeThis.filterReleasedItems(todayIsoDate)
    return base.copy(
        moreLikeThis = releasedMoreLikeThis,
        moreLikeThisSource = base.moreLikeThisSource.takeIf { releasedMoreLikeThis.isNotEmpty() },
        collectionItems = base.collectionItems.filterReleasedItems(todayIsoDate),
    )
}

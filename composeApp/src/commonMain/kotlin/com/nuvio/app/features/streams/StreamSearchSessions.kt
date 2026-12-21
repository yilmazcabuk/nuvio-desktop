package com.nuvio.app.features.streams

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.debrid.LocalDebridAvailabilityService
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.servers.ServerStreamSource
import com.nuvio.app.features.usenet.UsenetStreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.streams_failed_to_load_scraper
import org.jetbrains.compose.resources.getString

internal fun StreamSearchTargets(
    type: String,
    videoId: String,
    season: Int?,
    episode: Int?,
    streamAddons: List<InstalledStreamAddonTarget>,
    serverSources: List<ServerStreamSource>,
    pluginProviderGroups: List<PluginProviderGroup>,
    usenetSource: UsenetStreamSource? = null,
    debridConfiguration: String = LocalDebridAvailabilityService.cacheCheckConfiguration(),
): StreamSearchPlan = StreamSearchPlan(
    type, videoId, season, episode, streamAddons,
    serverSources.map { ServerSearch(it.addonId, it::load) },
    pluginProviderGroups,
    usenetSource?.let { UsenetSearch(it.configurationKey, it::search) },
    debridConfiguration,
)

internal object StreamSearchSessions {
    private val log = Logger.withTag("StreamSearchSessions")
    private val queries = SearchStreams(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        nowMs = ::epochMs,
        debrid = LocalDebridAvailabilityService,
        loadAddon = { addon, targets, forceRefresh ->
            val url = buildAddonResourceUrl(
                manifestUrl = addon.manifest.transportUrl,
                resource = "stream",
                type = targets.type,
                id = targets.videoId,
            )
            log.d { "Fetching streams from: $url" }
            val payload = fetchAddonResponseText(url = url, forceRefresh = forceRefresh)
            StreamParser.parse(
                payload = payload,
                addonName = addon.addonName,
                addonId = addon.addonId,
                addonLogo = addon.manifest.logoUrl,
            )
        },
        execute = PluginRepository::executeScraper,
        scraperFailure = { getString(Res.string.streams_failed_to_load_scraper, it) },
        trace = { message -> log.d { message } },
        warn = { error, message -> log.w(error) { message } },
    )

    fun search(profileId: Int, targets: StreamSearchPlan, forceRefresh: Boolean): Flow<StreamLoadCompletion> =
        queries.search(profileId, targets, forceRefresh)

    suspend fun clear() = queries.clear()
}

/** Ends the loading state of sources a dropped search never reported. */
internal fun StreamsUiState.withoutPendingGroups(): StreamsUiState {
    if (groups.none { it.isLoading } && !isAnyLoading) return this
    val settled = groups.map { group -> if (group.isLoading) group.copy(isLoading = false) else group }
    return copy(
        groups = settled,
        isAnyLoading = false,
        emptyStateReason = settled.toEmptyStateReason(anyLoading = false),
    )
}

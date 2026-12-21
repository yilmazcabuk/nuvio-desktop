package com.nuvio.app.features.streams

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.debrid.LocalDebridAvailabilityService
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.plugins.pluginContentId
import com.nuvio.app.features.servers.ServerStreamSource
import com.nuvio.app.features.usenet.UsenetStreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.streams_failed_to_load_scraper
import org.jetbrains.compose.resources.getString

/** The addons, servers and plugin scrapers one search queries. */
internal class StreamSearchTargets(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val streamAddons: List<InstalledStreamAddonTarget>,
    val serverSources: List<ServerStreamSource>,
    val pluginProviderGroups: List<PluginProviderGroup>,
    /** The built-in Usenet search, when it is set up and can search this title. */
    val usenetSource: UsenetStreamSource? = null,
    /** The debrid account streams are checked with, as the checked streams are kept with the search. */
    val debridConfiguration: String = LocalDebridAvailabilityService.cacheCheckConfiguration(),
) {
    /** Changes whenever the queried sources or the debrid account change, so a search for an older setup is not reused. */
    val sourceConfiguration: String
        get() = buildList {
            streamAddons.forEach { add("addon:${it.addonId}") }
            serverSources.forEach { add("server:${it.addonId}") }
            usenetSource?.let { add("usenet:${it.configurationKey}") }
            pluginProviderGroups.forEach { group ->
                add("plugin:${group.addonId}:${group.scrapers.joinToString(",") { it.id }}")
            }
            add("debrid:$debridConfiguration")
        }.joinToString("|")
}

internal object StreamSearchSessions {
    private val log = Logger.withTag("StreamSearchSessions")
    private val searches = SharedStreamSearch<StreamLoadCompletion>(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        nowMs = ::epochMs,
        hasStreams = { completion ->
            when (completion) {
                is StreamLoadCompletion.Addon -> completion.group.streams.isNotEmpty()
                is StreamLoadCompletion.PluginScraper -> completion.streams.isNotEmpty()
            }
        },
        onJoin = { key -> log.d { "Joining source search for ${key.type} ${key.videoId}" } },
    )

    fun search(
        profileId: Int,
        targets: StreamSearchTargets,
        forceRefresh: Boolean,
    ): Flow<StreamLoadCompletion> {
        val key = StreamSearchKey(
            profileId = profileId,
            type = targets.type,
            videoId = targets.videoId,
            season = targets.season,
            episode = targets.episode,
            sourceConfiguration = targets.sourceConfiguration,
        )
        return searches.search(key, { streamSearchTasks(targets, forceRefresh) }, forceRefresh)
    }

    suspend fun clear() = searches.clear()
}

/** Queries every addon, server and plugin scraper of [targets] in parallel and reports each result. */
private fun streamSearchTasks(
    targets: StreamSearchTargets,
    forceRefresh: Boolean,
): List<StreamSearchTask<StreamLoadCompletion>> = buildList {
    val log = Logger.withTag("StreamSearch")
    targets.streamAddons.forEach { addon ->
        add(StreamSearchTask { onCompletion ->
            val url = buildAddonResourceUrl(
                manifestUrl = addon.manifest.transportUrl,
                resource = "stream",
                type = targets.type,
                id = targets.videoId,
            )
            log.d { "Fetching streams from: $url" }
            val group = runCatchingUnlessCancelled {
                val payload = fetchAddonResponseText(url = url, forceRefresh = forceRefresh)
                StreamParser.parse(
                    payload = payload,
                    addonName = addon.addonName,
                    addonId = addon.addonId,
                    addonLogo = addon.manifest.logoUrl,
                )
            }.fold(
                onSuccess = { streams ->
                    log.d { "Got ${streams.size} streams from ${addon.addonName}" }
                    AddonStreamGroup(addon.addonName, addon.addonId, streams, isLoading = false)
                },
                onFailure = { error ->
                    log.w(error) { "Failed to fetch streams from ${addon.addonName}" }
                    AddonStreamGroup(addon.addonName, addon.addonId, emptyList(), isLoading = false, error = error.message)
                },
            )
            onCompletion(StreamLoadCompletion.Addon(group.withDebridAvailability()))
        })
    }

    targets.serverSources.forEach { source ->
        add(StreamSearchTask { onCompletion -> onCompletion(StreamLoadCompletion.Addon(source.load())) })
    }

    targets.usenetSource?.let { source ->
        // Each update replaces the group; it stays loading until every indexer answered.
        add(StreamSearchTask { onCompletion -> source.search().collect { group -> onCompletion(StreamLoadCompletion.Addon(group)) } })
    }

    targets.pluginProviderGroups.forEach { providerGroup ->
        providerGroup.scrapers.forEach { scraper ->
            add(StreamSearchTask { onCompletion ->
                val completion = PluginRepository.executeScraper(
                    scraper = scraper,
                    tmdbId = pluginContentId(
                        videoId = targets.videoId,
                        season = targets.season,
                        episode = targets.episode,
                    ),
                    mediaType = targets.type,
                    season = targets.season,
                    episode = targets.episode,
                ).fold(
                    onSuccess = { results ->
                        StreamLoadCompletion.PluginScraper(
                            addonId = providerGroup.addonId,
                            streams = results.map { result ->
                                result.toStreamItem(
                                    scraper = scraper,
                                    addonName = providerGroup.addonName,
                                    addonId = providerGroup.addonId,
                                    includeScraperNameInSubtitle = false,
                                )
                            },
                            error = null,
                        )
                    },
                    onFailure = { error ->
                        log.w(error) { "Plugin scraper failed: ${scraper.name}" }
                        StreamLoadCompletion.PluginScraper(
                            addonId = providerGroup.addonId,
                            streams = emptyList(),
                            error = error.message ?: getString(Res.string.streams_failed_to_load_scraper, scraper.name),
                        )
                    },
                )
                onCompletion(completion)
            })
        }
    }
}

/**
 * Checks which torrents of an installed addon are cached with the debrid service, once per search
 * as on TV, so every screen joining the search gets the checked streams instead of asking again.
 * A failed check leaves the streams unchecked rather than ending the whole search.
 */
private suspend fun AddonStreamGroup.withDebridAvailability(): AddonStreamGroup {
    if (streams.isEmpty()) return this
    val eligibleGroupIds = setOf(addonId)
    if (!LocalDebridAvailabilityService.hasPendingCacheCheck(listOf(this), eligibleGroupIds)) return this
    val checking = LocalDebridAvailabilityService.markChecking(listOf(this), eligibleGroupIds).firstOrNull() ?: this
    return runCatchingUnlessCancelled {
        LocalDebridAvailabilityService.annotateCachedAvailability(listOf(checking), eligibleGroupIds).firstOrNull()
    }.getOrNull() ?: this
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

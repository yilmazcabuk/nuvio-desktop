package com.nuvio.app.features.streams

import com.nuvio.app.features.debrid.CheckDebridAvailability
import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginScraper
import kotlinx.coroutines.CancellationException
import com.nuvio.app.features.plugins.pluginContentId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

class ServerSearch(val addonId: String, val load: suspend () -> AddonStreamGroup)
class UsenetSearch(val configurationKey: String, val search: () -> Flow<AddonStreamGroup>)

/** The addons, servers and plugin scrapers one search queries. */
class StreamSearchPlan(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val streamAddons: List<InstalledStreamAddonTarget>,
    val serverSources: List<ServerSearch>,
    val pluginProviderGroups: List<PluginProviderGroup>,
    /** The built-in Usenet search, when it is set up and can search this title. */
    val usenetSource: UsenetSearch? = null,
    /** The debrid account streams are checked with, as the checked streams are kept with the search. */
    val debridConfiguration: String,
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

class SearchStreams(
    scope: CoroutineScope,
    nowMs: () -> Long,
    private val debrid: CheckDebridAvailability,
    private val loadAddon: suspend (InstalledStreamAddonTarget, StreamSearchPlan, Boolean) -> List<StreamItem>,
    private val execute: suspend (PluginScraper, String, String, Int?, Int?) -> Result<List<PluginRuntimeResult>>,
    private val scraperFailure: suspend (String) -> String,
    private val trace: (String) -> Unit = {},
    private val warn: (Throwable, String) -> Unit = { _, _ -> },
) {
    private val searches = SharedStreamSearch<StreamLoadCompletion>(
        scope = scope,
        nowMs = nowMs,
        hasStreams = { completion ->
            when (completion) {
                is StreamLoadCompletion.Addon -> completion.group.streams.isNotEmpty()
                is StreamLoadCompletion.PluginScraper -> completion.streams.isNotEmpty()
            }
        },
        onJoin = { key -> trace("Joining source search for ${key.type} ${key.videoId}") },
    )

    fun search(
        profileId: Int,
        targets: StreamSearchPlan,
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

    /** Queries every addon, server and plugin scraper of [targets] in parallel and reports each result. */
    private fun streamSearchTasks(
        targets: StreamSearchPlan,
        forceRefresh: Boolean,
    ): List<StreamSearchTask<StreamLoadCompletion>> = buildList {
        targets.streamAddons.forEach { addon ->
            add(StreamSearchTask { onCompletion ->
                val group = runCatchingUnlessCancelled {
                    loadAddon(addon, targets, forceRefresh)
                }.fold(
                    onSuccess = { streams ->
                        trace("Got ${streams.size} streams from ${addon.addonName}")
                        AddonStreamGroup(addon.addonName, addon.addonId, streams, isLoading = false)
                    },
                    onFailure = { error ->
                        warn(error, "Failed to fetch streams from ${addon.addonName}")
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
                    val completion = execute(
                        scraper,
                        pluginContentId(videoId = targets.videoId, season = targets.season, episode = targets.episode),
                        targets.type,
                        targets.season,
                        targets.episode,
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
                            warn(error, "Plugin scraper failed: ${scraper.name}")
                            StreamLoadCompletion.PluginScraper(
                                addonId = providerGroup.addonId,
                                streams = emptyList(),
                                error = error.message ?: scraperFailure(scraper.name),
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
        if (!debrid.hasPendingCacheCheck(listOf(this), eligibleGroupIds)) return this
        val checking = debrid.markChecking(listOf(this), eligibleGroupIds).firstOrNull() ?: this
        return runCatchingUnlessCancelled {
            debrid.annotateCachedAvailability(listOf(checking), eligibleGroupIds).firstOrNull()
        }.getOrNull() ?: this
    }
}

suspend fun <T> runCatchingUnlessCancelled(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

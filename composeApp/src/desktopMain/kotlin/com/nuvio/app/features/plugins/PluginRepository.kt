package com.nuvio.app.features.plugins

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.addons.ensureManifestSuffix
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfilePreload
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.plugins.runtime.PluginRuntime
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.plugins_error_enter_repo_url
import nuvio.composeapp.generated.resources.plugins_error_provider_not_found
import nuvio.composeapp.generated.resources.plugins_repository_already_installed
import nuvio.composeapp.generated.resources.plugins_repository_install_failed
import nuvio.composeapp.generated.resources.plugins_repository_refresh_failed
import org.jetbrains.compose.resources.getString

@Serializable
internal data class PluginRow(
    val url: String,
    val name: String? = null,
    val enabled: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("repo_type") val repoType: String? = null,
)

internal fun PluginRow.toRepositoryItem(manifestUrl: String, existing: PluginRepositoryItem?) =
    existing?.copy(enabled = enabled, repoType = repoType) ?: PluginRepositoryItem(
        manifestUrl = manifestUrl,
        name = name?.takeIf { it.isNotBlank() } ?: manifestUrl.substringBefore("?").substringAfterLast('/'),
        enabled = enabled,
        repoType = repoType,
    )

internal fun PluginRepositoryItem.toPluginRow(index: Int) = PluginRow(
    url = manifestUrl,
    name = name,
    enabled = enabled,
    sortOrder = index,
    repoType = repoType,
)

@Serializable
private data class PluginPushItem(
    val url: String,
    val name: String = "",
    val enabled: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

private data class PluginPersistenceSnapshot(
    val profileId: Int,
    val generation: Long,
    val revision: Long,
    val state: PluginsUiState,
)

private data class LoadedPluginState(
    val state: PluginsUiState,
    val requiresMigration: Boolean,
)

actual object PluginRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("PluginRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _uiState = MutableStateFlow(PluginsUiState())
    actual val uiState: StateFlow<PluginsUiState> = _uiState.asStateFlow()

    private var initialized = false
    private var currentProfileId = 1
    private val statePreload = ProfilePreload<LoadedPluginState>()
    private var preloadedState: LoadedPluginState? = null
    private val manager = ManagePluginRepositories(
        scope, _uiState,
        fetch = ::fetchRepositoryData,
        message = { issue ->
            getString(when (issue) {
                PluginRepositoryIssue.EMPTY_URL -> Res.string.plugins_error_enter_repo_url
                PluginRepositoryIssue.DUPLICATE -> Res.string.plugins_repository_already_installed
                PluginRepositoryIssue.INSTALL_FAILED -> Res.string.plugins_repository_install_failed
                PluginRepositoryIssue.REFRESH_FAILED -> Res.string.plugins_repository_refresh_failed
            })
        },
        persist = ::persist,
        push = ::pushToServer,
    )
    private val runner = RunPluginScraper(
        uiState,
        missing = { getString(Res.string.plugins_error_provider_not_found) },
        resolveId = { videoId, type -> TmdbService.ensureTmdbId(videoId, type) },
        run = { scraper, tmdbId, mediaType, season, episode, respectPause ->
            PluginRuntime.executePlugin(
                code = scraper.code,
                tmdbId = tmdbId,
                mediaType = mediaType,
                season = season,
                episode = episode,
                scraperId = scraper.id,
                respectSearchPause = respectPause,
            )
        },
    )
    private val persistenceGeneration = atomic(0L)
    private val persistenceRevision = atomic(0L)
    private val persistenceLock = SynchronizedObject()
    private val persistedRevisionByProfile = mutableMapOf<Int, Long>()

    actual fun initialize() {
        val effectiveProfileId = resolveEffectiveProfileId(ProfileRepository.activeProfileId)
        val shouldRefreshStoredRepos = !initialized || currentProfileId != effectiveProfileId
        ensureStateLoadedForProfile(effectiveProfileId)
        if (!shouldRefreshStoredRepos) return

        manager.refreshDue(currentEpochMillis())
    }

    actual suspend fun preload(profileId: Int) {
        val profile = ProfileRepository.state.value.profiles.firstOrNull { it.profileIndex == profileId }
        val effectiveProfileId = effectiveProfileId(profile, profileId)
        val loadedState = withContext(Dispatchers.Default) { loadStateAsUiState(effectiveProfileId) }
        statePreload.put(effectiveProfileId, loadedState)
    }

    actual fun onProfileChanged(profileId: Int) {
        val effectiveProfileId = resolveEffectiveProfileId(profileId)
        val preloaded = statePreload.take(effectiveProfileId)
        if (effectiveProfileId == currentProfileId && initialized) return

        manager.cancelAll()
        currentProfileId = effectiveProfileId
        initialized = false
        preloadedState = preloaded
        _uiState.value = PluginsUiState()
    }

    actual fun clearLocalState() {
        manager.cancelAll()
        persistenceGeneration.incrementAndGet()
        currentProfileId = 1
        initialized = false
        preloadedState = null
        _uiState.value = PluginsUiState()
    }

    actual suspend fun pullFromServer(profileId: Int) {
        val effectiveProfileId = resolveEffectiveProfileId(profileId)
        ensureStateLoadedForProfile(effectiveProfileId)
        runCatching {
            val native = NuvioApi.isActive
            val rows = if (native) {
                val data = NuvioApi.request("GET", "/v1/sync/profiles/$currentProfileId/plugins")
                json.decodeFromString<List<PluginRow>>(data).sortedBy { it.sortOrder }
            } else {
                SupabaseProvider.client.postgrest
                    .from("plugins")
                    .select {
                        filter { eq("profile_id", currentProfileId) }
                        order("sort_order", Order.ASCENDING)
                    }
                    .decodeList<PluginRow>()
            }

            if (currentProfileId != effectiveProfileId) return@runCatching
            val rowsByUrl = linkedMapOf<String, PluginRow>()
            rows.forEach { row -> rowsByUrl.getOrPut(ensureManifestSuffix(row.url)) { row } }
            val existingState = _uiState.value
            val existingReposByUrl = existingState.repositories.associateBy { it.manifestUrl }
            val incoming = rowsByUrl.map { (url, row) ->
                val metadata = if (native) row else PluginRow(url)
                metadata.toRepositoryItem(url, existingReposByUrl[url])
            }
            manager.restore(incoming, currentEpochMillis())
            initialized = true
        }.onFailure { error ->
            log.e(error) { "pullFromServer failed" }
        }
    }

    actual suspend fun addRepository(rawUrl: String): AddPluginRepositoryResult {
        initialize()
        return manager.install(rawUrl)
    }

    actual fun removeRepository(manifestUrl: String) {
        initialize()
        manager.remove(manifestUrl)
    }

    actual fun refreshAll() {
        initialize()
        manager.refreshAll()
    }

    actual fun refreshRepository(manifestUrl: String, pushAfterRefresh: Boolean) {
        initialize()
        manager.refresh(manifestUrl, pushAfterRefresh)
    }

    actual fun toggleScraper(scraperId: String, enabled: Boolean) {
        initialize()
        _uiState.update { it.withScraperEnabled(scraperId, enabled) }
        persist()
    }

    actual fun setPluginsEnabled(enabled: Boolean) {
        initialize()
        _uiState.update { it.copy(pluginsEnabled = enabled) }
        persist()
    }

    actual fun setGroupStreamsByRepository(enabled: Boolean) {
        initialize()
        _uiState.update { it.copy(groupStreamsByRepository = enabled) }
        persist()
    }

    actual fun setLocalPluginSearchPaused(paused: Boolean) {
        PluginRuntime.setSearchPaused(paused)
    }

    actual fun getEnabledScrapersForType(type: String): List<PluginScraper> {
        initialize()
        return _uiState.value.enabledScrapers(type)
    }

    actual suspend fun testScraper(scraperId: String): Result<List<PluginRuntimeResult>> {
        initialize()
        return runner.test(scraperId)
    }

    actual suspend fun executeScraper(
        scraper: PluginScraper,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): Result<List<PluginRuntimeResult>> = runner.execute(scraper, tmdbId, mediaType, season, episode)

    private suspend fun fetchRepositoryData(
        manifestUrl: String,
        previousScrapers: Map<String, PluginScraper>,
    ): Pair<PluginRepositoryItem, List<PluginScraper>> {
        val storageProfileId = currentProfileId
        return withContext(Dispatchers.Default) {
            val payload = httpGetText(manifestUrl)
            val manifest = PluginManifestParser.parse(payload)
            val scrapers = loadPluginScrapers(
                manifestUrl = manifestUrl,
                definitions = manifest.scrapers,
                platformTags = currentPluginPlatformTags(),
                previous = previousScrapers,
                fetch = { httpGetText(it) },
                cache = { scraperId, code ->
                    val cached = PluginStorage.saveScraperCode(
                        profileId = storageProfileId,
                        scraperId = scraperId,
                        code = code,
                        overwrite = true,
                    )
                    if (!cached) log.w { "Failed to cache plugin scraper $scraperId" }
                },
            ).map { loaded ->
                val info = loaded.definition
                PluginScraper(
                    id = loaded.id,
                    repositoryUrl = manifestUrl,
                    name = info.name,
                    description = info.description.orEmpty(),
                    version = info.version,
                    filename = info.filename,
                    supportedTypes = info.supportedTypes,
                    enabled = loaded.enabled,
                    manifestEnabled = info.enabled,
                    hasSettings = info.hasSettings,
                    logo = info.logo,
                    contentLanguage = info.contentLanguage ?: emptyList(),
                    formats = info.formats ?: info.supportedFormats,
                    code = loaded.code,
                )
            }

            val repo = PluginRepositoryItem(
                manifestUrl = manifestUrl,
                name = manifest.name,
                description = manifest.description,
                version = manifest.version,
                scraperCount = scrapers.size,
                lastUpdated = currentEpochMillis(),
                isRefreshing = false,
                errorMessage = null,
            )
            repo to scrapers
        }
    }

    private fun pushToServer() {
        val profileId = currentProfileId
        val repositories = _uiState.value.repositories
        scope.launch {
            runCatching {
                if (profileId != currentProfileId) return@runCatching
                if (NuvioApi.isActive) {
                    val rows = repositories.mapIndexed { index, repo -> repo.toPluginRow(index) }
                    NuvioApi.request("PUT", "/v1/sync/profiles/$profileId/plugins", buildJsonObject {
                        put("plugins", json.encodeToJsonElement(rows))
                    })
                } else {
                    val repos = repositories.mapIndexed { index, repo ->
                        PluginPushItem(url = repo.manifestUrl, name = repo.name, sortOrder = index)
                    }
                    val params = buildJsonObject {
                        put("p_profile_id", profileId)
                        put("p_plugins", json.encodeToJsonElement(repos))
                    }
                    SupabaseProvider.client.postgrest.rpc("sync_push_plugins", params)
                }
            }.onFailure { error ->
                log.e(error) { "pushToServer failed" }
            }
        }
    }

    private fun persist() {
        val snapshot = PluginPersistenceSnapshot(
            profileId = currentProfileId,
            generation = persistenceGeneration.value,
            revision = persistenceRevision.incrementAndGet(),
            state = _uiState.value,
        )
        val requiresCodeWrite = snapshot.state.scrapers.any { scraper ->
            !PluginStorage.hasScraperCode(snapshot.profileId, scraper.id)
        }
        if (requiresCodeWrite) {
            scope.launch { persist(snapshot) }
        } else {
            persist(snapshot)
        }
    }

    private fun persist(snapshot: PluginPersistenceSnapshot) {
        if (snapshot.generation != persistenceGeneration.value) return
        var cached = true
        snapshot.state.scrapers.forEach { scraper ->
            val scraperCached = PluginStorage.saveScraperCode(
                profileId = snapshot.profileId,
                scraperId = scraper.id,
                code = scraper.code,
                overwrite = false,
            )
            cached = scraperCached && cached
        }
        if (!cached || snapshot.generation != persistenceGeneration.value) {
            if (!cached) {
                log.w { "Failed to persist plugin scraper cache for profile ${snapshot.profileId}" }
            }
            return
        }

        synchronized(persistenceLock) {
            if (snapshot.generation != persistenceGeneration.value) return@synchronized
            val persistedRevision = persistedRevisionByProfile[snapshot.profileId] ?: Long.MIN_VALUE
            if (snapshot.revision < persistedRevision) return@synchronized
            val payload = snapshot.state.toStoredPluginsState()
            PluginStorage.saveState(snapshot.profileId, json.encodeToString(payload))
            persistedRevisionByProfile[snapshot.profileId] = snapshot.revision
        }
    }

    private fun loadStoredState(profileId: Int): StoredPluginsState? {
        val raw = PluginStorage.loadState(profileId)?.trim().orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            json.decodeFromString<StoredPluginsState>(raw)
        }.getOrNull()
    }

    private fun ensureStateLoadedForProfile(profileId: Int) {
        if (initialized && currentProfileId == profileId) return

        if (currentProfileId != profileId) {
            manager.cancelAll()
        }

        val preloaded = preloadedState.takeIf { currentProfileId == profileId }
        preloadedState = null
        currentProfileId = profileId
        val loadedState = preloaded ?: loadStateAsUiState(profileId)
        _uiState.value = loadedState.state
        initialized = true
        if (loadedState.requiresMigration) persist()
    }

    private fun loadStateAsUiState(profileId: Int): LoadedPluginState {
        val stored = loadStoredState(profileId)
        var requiresMigration = false
        val scrapers = stored?.scrapers
            ?.mapNotNull { storedScraper ->
                storedScraper.restorePluginScraper { scraperId ->
                    PluginStorage.loadScraperCode(profileId, scraperId)
                }?.also { restored ->
                    requiresMigration = requiresMigration || restored.requiresMigration
                }?.scraper
            }
            ?: emptyList()
        return LoadedPluginState(
            state = PluginsUiState(
                pluginsEnabled = stored?.pluginsEnabled ?: true,
                groupStreamsByRepository = stored?.groupStreamsByRepository ?: false,
                repositories = stored?.repositories
                    ?.map {
                        PluginRepositoryItem(
                            manifestUrl = it.manifestUrl,
                            name = it.name,
                            description = it.description,
                            version = it.version,
                            scraperCount = it.scraperCount,
                            lastUpdated = it.lastUpdated,
                            enabled = it.enabled,
                            repoType = it.repoType,
                            isRefreshing = false,
                            errorMessage = null,
                        )
                    }
                    ?: emptyList(),
                scrapers = scrapers,
            ),
            requiresMigration = requiresMigration,
        )
    }

    private fun resolveEffectiveProfileId(profileId: Int): Int =
        effectiveProfileId(ProfileRepository.state.value.activeProfile, profileId)

    private fun effectiveProfileId(profile: NuvioProfile?, profileId: Int): Int =
        if (profile != null && !profile.id.isBlank() && profile.usesPrimaryPlugins) 1 else profileId
}

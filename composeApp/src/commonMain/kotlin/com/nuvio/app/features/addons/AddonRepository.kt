package com.nuvio.app.features.addons

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.sync.putSyncOriginClientId
import com.nuvio.app.features.profiles.ProfileRepository
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

@Serializable
private data class AddonRow(
    val url: String,
    val name: String? = null,
    val enabled: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
private data class AddonPushItem(
    val url: String,
    val name: String = "",
    val enabled: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

object AddonRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("AddonRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _uiState = MutableStateFlow(AddonsUiState())
    val uiState: StateFlow<AddonsUiState> = _uiState.asStateFlow()

    private var initialized = false
    private var currentProfileId: Int = 1
    private val manager = ManageAddons(
        scope, _uiState,
        canEdit = { !isUsingPrimaryAddonsFromSecondaryProfile() },
        load = { url, force ->
            AddonManifestParser.parse(manifestUrl = url, payload = fetchAddonResponseText(url, forceRefresh = force))
        },
        unavailable = { getString(Res.string.addon_load_manifest_failed) },
        persist = ::persist,
        push = ::pushToServer,
    )
    private val pushes = PushAddons(
        scope, allowed = { shouldPushAddonsToServer(AuthRepository.state.value) },
        save = ::saveRemote,
        failed = { error -> log.e(error) { "pushToServer() — FAILED" } },
    )

    fun initialize() {
        val effectiveProfileId = resolveEffectiveProfileId(ProfileRepository.activeProfileId)
        if (initialized) return
        initialized = true
        currentProfileId = effectiveProfileId
        log.d { "initialize() — loading local addons for profile $currentProfileId" }

        val storedUrls = dedupeManifestUrls(AddonStorage.loadInstalledAddonUrls(currentProfileId))
        val enabledByUrl = loadLocalEnabledStates()
        log.d { "initialize() — local addon count: ${storedUrls.size}" }
        if (storedUrls.isEmpty()) return

        manager.restore(storedUrls.map { AddonSubscription(it, enabled = enabledByUrl[it]) }, save = false)
    }

    fun onProfileChanged(profileId: Int) {
        val effectiveProfileId = resolveEffectiveProfileId(profileId)
        if (effectiveProfileId == currentProfileId && initialized) return
        manager.cancelAll()
        currentProfileId = effectiveProfileId
        initialized = false
        _uiState.value = AddonsUiState()
    }

    fun clearLocalState() {
        manager.cancelAll()
        pushes.cancelAll()
        currentProfileId = 1
        initialized = false
        _uiState.value = AddonsUiState()
    }

    suspend fun pullFromServer(profileId: Int) {
        val targetProfile = resolveEffectiveProfileId(profileId)
        currentProfileId = targetProfile
        log.i { "pullFromServer() — profileId=$profileId, initialized=$initialized" }
        runCatching {
            val rows = if (NuvioApi.isActive) {
                val data = NuvioApi.request("GET", "/v1/sync/profiles/$currentProfileId/addons")
                json.decodeFromString<List<AddonRow>>(data).sortedBy { it.sortOrder }
            } else {
                SupabaseProvider.client.postgrest
                    .from("addons")
                    .select {
                        filter { eq("profile_id", currentProfileId) }
                        order("sort_order", Order.ASCENDING)
                    }
                    .decodeList<AddonRow>()
            }

            if (currentProfileId != targetProfile) return@runCatching
            val urls = rows.map { AddonSubscription(ensureManifestSuffix(it.url), it.name, it.enabled) }
            manager.restore(urls, save = true)
            initialized = true
            log.i { "pullFromServer() — applied ${urls.size} addons to state" }
        }.onFailure { e ->
            log.e(e) { "pullFromServer() — FAILED" }
        }
    }

    suspend fun awaitManifestsLoaded() = manager.awaitManifestsLoaded()

    private val _pendingTrackingConsent = MutableStateFlow<AddonManifest?>(null)
    val pendingTrackingConsent: StateFlow<AddonManifest?> = _pendingTrackingConsent.asStateFlow()

    fun requestTrackingConsent(manifest: AddonManifest) {
        _pendingTrackingConsent.value = manifest
    }

    fun dismissTrackingConsent() {
        _pendingTrackingConsent.value = null
    }

    private val installAddon = InstallAddon(
        canEdit = { !isUsingPrimaryAddonsFromSecondaryProfile() },
        normalize = { raw ->
            require(raw.isNotBlank()) { runBlocking { getString(Res.string.addons_error_enter_url) } }
            normalizeAddonManifestUrl(raw)
        },
        installed = { url -> _uiState.value.addons.any { it.manifestUrl == url } },
        load = { url ->
            withContext(Dispatchers.Default) {
                AddonManifestParser.parse(manifestUrl = url, payload = fetchAddonResponseText(url))
            }
        },
        save = manager::installManifest,
        message = { failure ->
            getString(
                when (failure) {
                    InstallationFailure.PrimaryProfileRequired -> Res.string.profile_primary_addons_required
                    InstallationFailure.InvalidUrl -> Res.string.addon_invalid_url
                    InstallationFailure.AlreadyInstalled -> Res.string.addon_already_installed
                    InstallationFailure.ManifestUnavailable -> Res.string.addon_load_manifest_failed
                },
            )
        },
    )

    suspend fun installWithTrackingConsent(manifest: AddonManifest): AddAddonResult {
        _pendingTrackingConsent.value = null
        return installAddon.confirmConsent(manifest)
    }

    suspend fun addAddon(rawUrl: String): AddAddonResult = installAddon(rawUrl)

    fun removeAddon(manifestUrl: String) = manager.removeAddon(manifestUrl)

    fun moveAddon(fromIndex: Int, toIndex: Int): Boolean = manager.moveAddon(fromIndex, toIndex)

    fun setAddonEnabled(manifestUrl: String, enabled: Boolean) = manager.setAddonEnabled(manifestUrl, enabled)

    fun refreshAll() = manager.refreshAll()

    fun refreshAddon(manifestUrl: String, forceRefresh: Boolean = false) = manager.refreshAddon(manifestUrl, forceRefresh)

    private fun pushToServer() {
        if (!isUsingPrimaryAddonsFromSecondaryProfile()) pushes.schedule(currentProfileId, _uiState.value.addons)
    }

    private suspend fun saveRemote(profileId: Int, snapshot: List<ManagedAddon>) {
        val addons = snapshot.mapIndexed { index, addon ->
            AddonPushItem(
                url = addon.manifestUrl,
                name = addon.userSetName?.takeIf { it.isNotBlank() } ?: addon.manifest?.name ?: "",
                enabled = addon.enabled,
                sortOrder = index,
            )
        }
        val entries = json.encodeToJsonElement(addons)
        if (NuvioApi.isActive) {
            NuvioApi.request("PUT", "/v1/sync/profiles/$profileId/addons", buildJsonObject {
                put("addons", entries)
            })
        } else {
            val params = buildJsonObject {
                put("p_profile_id", profileId)
                put("p_addons", entries)
                putSyncOriginClientId()
            }
            SupabaseProvider.client.postgrest.rpc("sync_push_addons", params)
        }
    }

    private fun persist() {
        val addons = _uiState.value.addons
        AddonStorage.saveInstalledAddonUrls(
            currentProfileId,
            dedupeManifestUrls(addons.map { it.manifestUrl }),
        )
        AddonStorage.saveAddonEnabledStates(
            currentProfileId,
            addons.associate { it.manifestUrl to it.enabled },
        )
    }

    private fun loadLocalEnabledStates(): Map<String, Boolean> =
        AddonStorage.loadAddonEnabledStates(currentProfileId)
            .mapKeys { (url, _) -> ensureManifestSuffix(url) }

    private fun resolveEffectiveProfileId(profileId: Int): Int {
        val active = ProfileRepository.state.value.activeProfile
        return if (active != null && active.profileIndex != 1 && active.usesPrimaryAddons) 1 else profileId
    }

    private fun isUsingPrimaryAddonsFromSecondaryProfile(): Boolean {
        val active = ProfileRepository.state.value.activeProfile
        return active != null && active.profileIndex != 1 && active.usesPrimaryAddons
    }
}

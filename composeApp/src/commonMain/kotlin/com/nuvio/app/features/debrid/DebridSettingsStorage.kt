package com.nuvio.app.features.debrid

import com.nuvio.app.core.storage.ProfilePreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.decodeSyncBoolean
import com.nuvio.app.core.sync.decodeSyncInt
import com.nuvio.app.core.sync.decodeSyncString
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncInt
import com.nuvio.app.core.sync.encodeSyncString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object DebridSettingsStorage : ProfilePreferences("nuvio_debrid_settings") {
    private const val enabledKey = "debrid_enabled"
    private const val cloudLibraryEnabledKey = "debrid_cloud_library_enabled"
    private const val preferredResolverProviderIdKey = "debrid_preferred_resolver_provider_id"
    private const val torboxApiKeyKey = "debrid_torbox_api_key"
    private const val realDebridApiKeyKey = "debrid_real_debrid_api_key"
    private const val instantPlaybackPreparationLimitKey = "debrid_instant_playback_preparation_limit"
    private const val streamMaxResultsKey = "debrid_stream_max_results"
    private const val streamSortModeKey = "debrid_stream_sort_mode"
    private const val streamMinimumQualityKey = "debrid_stream_minimum_quality"
    private const val streamDolbyVisionFilterKey = "debrid_stream_dolby_vision_filter"
    private const val streamHdrFilterKey = "debrid_stream_hdr_filter"
    private const val streamCodecFilterKey = "debrid_stream_codec_filter"
    private const val streamPreferencesKey = "debrid_stream_preferences"
    private const val streamNameTemplateKey = "debrid_stream_name_template"
    private const val streamDescriptionTemplateKey = "debrid_stream_description_template"
    private const val pendingDeviceAuthorizationPrefix = "debrid_pending_device_authorization_"

    fun loadEnabled(): Boolean? = loadBoolean(enabledKey)
    fun saveEnabled(enabled: Boolean) = saveBoolean(enabledKey, enabled)
    fun loadCloudLibraryEnabled(): Boolean? = loadBoolean(cloudLibraryEnabledKey)
    fun saveCloudLibraryEnabled(enabled: Boolean) = saveBoolean(cloudLibraryEnabledKey, enabled)
    fun loadPreferredResolverProviderId(): String? = loadString(preferredResolverProviderIdKey)
    fun savePreferredResolverProviderId(providerId: String) = saveString(preferredResolverProviderIdKey, providerId)
    fun loadProviderApiKey(providerId: String): String? = loadString(providerApiKeyKey(providerId))
    fun saveProviderApiKey(providerId: String, apiKey: String) = saveString(providerApiKeyKey(providerId), apiKey)
    fun loadTorboxApiKey(): String? = loadProviderApiKey(DebridProviders.TORBOX_ID)
    fun saveTorboxApiKey(apiKey: String) = saveProviderApiKey(DebridProviders.TORBOX_ID, apiKey)
    fun loadRealDebridApiKey(): String? = loadProviderApiKey(DebridProviders.REAL_DEBRID_ID)
    fun saveRealDebridApiKey(apiKey: String) = saveProviderApiKey(DebridProviders.REAL_DEBRID_ID, apiKey)
    fun loadInstantPlaybackPreparationLimit(): Int? = loadInt(instantPlaybackPreparationLimitKey)
    fun saveInstantPlaybackPreparationLimit(limit: Int) = saveInt(instantPlaybackPreparationLimitKey, limit)
    fun loadStreamMaxResults(): Int? = loadInt(streamMaxResultsKey)
    fun saveStreamMaxResults(maxResults: Int) = saveInt(streamMaxResultsKey, maxResults)
    fun loadStreamSortMode(): String? = loadString(streamSortModeKey)
    fun saveStreamSortMode(mode: String) = saveString(streamSortModeKey, mode)
    fun loadStreamMinimumQuality(): String? = loadString(streamMinimumQualityKey)
    fun saveStreamMinimumQuality(quality: String) = saveString(streamMinimumQualityKey, quality)
    fun loadStreamDolbyVisionFilter(): String? = loadString(streamDolbyVisionFilterKey)
    fun saveStreamDolbyVisionFilter(filter: String) = saveString(streamDolbyVisionFilterKey, filter)
    fun loadStreamHdrFilter(): String? = loadString(streamHdrFilterKey)
    fun saveStreamHdrFilter(filter: String) = saveString(streamHdrFilterKey, filter)
    fun loadStreamCodecFilter(): String? = loadString(streamCodecFilterKey)
    fun saveStreamCodecFilter(filter: String) = saveString(streamCodecFilterKey, filter)
    fun loadStreamPreferences(): String? = loadString(streamPreferencesKey)
    fun saveStreamPreferences(preferences: String) = saveString(streamPreferencesKey, preferences)
    fun loadStreamNameTemplate(): String? = loadString(streamNameTemplateKey)
    fun saveStreamNameTemplate(template: String) = saveString(streamNameTemplateKey, template)
    fun loadStreamDescriptionTemplate(): String? = loadString(streamDescriptionTemplateKey)
    fun saveStreamDescriptionTemplate(template: String) = saveString(streamDescriptionTemplateKey, template)
    fun loadPendingDeviceAuthorization(providerId: String): String? =
        loadString(pendingDeviceAuthorizationKey(providerId))

    fun savePendingDeviceAuthorization(providerId: String, payload: String) =
        saveString(pendingDeviceAuthorizationKey(providerId), payload)

    fun clearPendingDeviceAuthorization(providerId: String) =
        store.remove(ProfileScopedKey.of(pendingDeviceAuthorizationKey(providerId)))

    fun exportToSyncPayload(): JsonObject = buildJsonObject {
        loadEnabled()?.let { put(enabledKey, encodeSyncBoolean(it)) }
        loadCloudLibraryEnabled()?.let { put(cloudLibraryEnabledKey, encodeSyncBoolean(it)) }
        loadPreferredResolverProviderId()?.let { put(preferredResolverProviderIdKey, encodeSyncString(it)) }
        DebridProviders.all().forEach { provider ->
            loadProviderApiKey(provider.id)?.let { put(providerApiKeyKey(provider.id), encodeSyncString(it)) }
        }
        loadInstantPlaybackPreparationLimit()?.let { put(instantPlaybackPreparationLimitKey, encodeSyncInt(it)) }
        loadStreamMaxResults()?.let { put(streamMaxResultsKey, encodeSyncInt(it)) }
        loadStreamSortMode()?.let { put(streamSortModeKey, encodeSyncString(it)) }
        loadStreamMinimumQuality()?.let { put(streamMinimumQualityKey, encodeSyncString(it)) }
        loadStreamDolbyVisionFilter()?.let { put(streamDolbyVisionFilterKey, encodeSyncString(it)) }
        loadStreamHdrFilter()?.let { put(streamHdrFilterKey, encodeSyncString(it)) }
        loadStreamCodecFilter()?.let { put(streamCodecFilterKey, encodeSyncString(it)) }
        loadStreamPreferences()?.let { put(streamPreferencesKey, encodeSyncString(it)) }
        loadStreamNameTemplate()?.let { put(streamNameTemplateKey, encodeSyncString(it)) }
        loadStreamDescriptionTemplate()?.let { put(streamDescriptionTemplateKey, encodeSyncString(it)) }
    }

    fun replaceFromSyncPayload(payload: JsonObject) {
        store.removeAll(syncKeys().map(ProfileScopedKey::of))
        payload.decodeSyncBoolean(enabledKey)?.let(::saveEnabled)
        payload.decodeSyncBoolean(cloudLibraryEnabledKey)?.let(::saveCloudLibraryEnabled)
        payload.decodeSyncString(preferredResolverProviderIdKey)?.let(::savePreferredResolverProviderId)
        DebridProviders.all().forEach { provider ->
            payload.decodeSyncString(providerApiKeyKey(provider.id))?.let { saveProviderApiKey(provider.id, it) }
        }
        payload.decodeSyncInt(instantPlaybackPreparationLimitKey)?.let(::saveInstantPlaybackPreparationLimit)
        payload.decodeSyncInt(streamMaxResultsKey)?.let(::saveStreamMaxResults)
        payload.decodeSyncString(streamSortModeKey)?.let(::saveStreamSortMode)
        payload.decodeSyncString(streamMinimumQualityKey)?.let(::saveStreamMinimumQuality)
        payload.decodeSyncString(streamDolbyVisionFilterKey)?.let(::saveStreamDolbyVisionFilter)
        payload.decodeSyncString(streamHdrFilterKey)?.let(::saveStreamHdrFilter)
        payload.decodeSyncString(streamCodecFilterKey)?.let(::saveStreamCodecFilter)
        payload.decodeSyncString(streamPreferencesKey)?.let(::saveStreamPreferences)
        payload.decodeSyncString(streamNameTemplateKey)?.let(::saveStreamNameTemplate)
        payload.decodeSyncString(streamDescriptionTemplateKey)?.let(::saveStreamDescriptionTemplate)
    }

    private fun syncKeys(): List<String> =
        listOf(
            enabledKey,
            cloudLibraryEnabledKey,
            preferredResolverProviderIdKey,
            instantPlaybackPreparationLimitKey,
            streamMaxResultsKey,
            streamSortModeKey,
            streamMinimumQualityKey,
            streamDolbyVisionFilterKey,
            streamHdrFilterKey,
            streamCodecFilterKey,
            streamPreferencesKey,
            streamNameTemplateKey,
            streamDescriptionTemplateKey,
        ) + DebridProviders.all().map { providerApiKeyKey(it.id) }

    private fun providerApiKeyKey(providerId: String): String {
        val normalized = DebridProviders.byId(providerId)?.id
            ?: providerId.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "_")
        return when (normalized) {
            DebridProviders.TORBOX_ID -> torboxApiKeyKey
            DebridProviders.REAL_DEBRID_ID -> realDebridApiKeyKey
            else -> "debrid_${normalized}_api_key"
        }
    }

    private fun pendingDeviceAuthorizationKey(providerId: String): String {
        val normalized = DebridProviders.byId(providerId)?.id
            ?: providerId.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "_")
        return "$pendingDeviceAuthorizationPrefix$normalized"
    }
}

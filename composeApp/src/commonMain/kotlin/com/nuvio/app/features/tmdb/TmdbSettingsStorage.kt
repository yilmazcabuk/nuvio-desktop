package com.nuvio.app.features.tmdb

import com.nuvio.app.core.storage.ProfilePreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.decodeSyncBoolean
import com.nuvio.app.core.sync.decodeSyncString
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object TmdbSettingsStorage : ProfilePreferences("nuvio_tmdb_settings") {
    private const val enabledKey = "tmdb_enabled"
    private const val apiKeyKey = "tmdb_api_key"
    private const val languageKey = "tmdb_language"
    private const val useTrailersKey = "tmdb_use_trailers"
    private const val useArtworkKey = "tmdb_use_artwork"
    private const val useBasicInfoKey = "tmdb_use_basic_info"
    private const val useDetailsKey = "tmdb_use_details"
    private const val useCreditsKey = "tmdb_use_credits"
    private const val useProductionsKey = "tmdb_use_productions"
    private const val useNetworksKey = "tmdb_use_networks"
    private const val useEpisodesKey = "tmdb_use_episodes"
    private const val useSeasonPostersKey = "tmdb_use_season_posters"
    private const val useMoreLikeThisKey = "tmdb_use_more_like_this"
    private const val useCollectionsKey = "tmdb_use_collections"
    private val syncKeys = listOf(
        enabledKey,
        languageKey,
        useTrailersKey,
        useArtworkKey,
        useBasicInfoKey,
        useDetailsKey,
        useCreditsKey,
        useProductionsKey,
        useNetworksKey,
        useEpisodesKey,
        useSeasonPostersKey,
        useMoreLikeThisKey,
        useCollectionsKey,
    )

    fun loadEnabled(): Boolean? = loadBoolean(enabledKey)
    fun saveEnabled(enabled: Boolean) = saveBoolean(enabledKey, enabled)
    fun loadApiKey(): String? = loadString(apiKeyKey)
    fun saveApiKey(apiKey: String) = saveString(apiKeyKey, apiKey)
    fun loadLanguage(): String? = loadString(languageKey)
    fun saveLanguage(language: String) = saveString(languageKey, language)
    fun loadUseTrailers(): Boolean? = loadBoolean(useTrailersKey)
    fun saveUseTrailers(enabled: Boolean) = saveBoolean(useTrailersKey, enabled)
    fun loadUseArtwork(): Boolean? = loadBoolean(useArtworkKey)
    fun saveUseArtwork(enabled: Boolean) = saveBoolean(useArtworkKey, enabled)
    fun loadUseBasicInfo(): Boolean? = loadBoolean(useBasicInfoKey)
    fun saveUseBasicInfo(enabled: Boolean) = saveBoolean(useBasicInfoKey, enabled)
    fun loadUseDetails(): Boolean? = loadBoolean(useDetailsKey)
    fun saveUseDetails(enabled: Boolean) = saveBoolean(useDetailsKey, enabled)
    fun loadUseCredits(): Boolean? = loadBoolean(useCreditsKey)
    fun saveUseCredits(enabled: Boolean) = saveBoolean(useCreditsKey, enabled)
    fun loadUseProductions(): Boolean? = loadBoolean(useProductionsKey)
    fun saveUseProductions(enabled: Boolean) = saveBoolean(useProductionsKey, enabled)
    fun loadUseNetworks(): Boolean? = loadBoolean(useNetworksKey)
    fun saveUseNetworks(enabled: Boolean) = saveBoolean(useNetworksKey, enabled)
    fun loadUseEpisodes(): Boolean? = loadBoolean(useEpisodesKey)
    fun saveUseEpisodes(enabled: Boolean) = saveBoolean(useEpisodesKey, enabled)
    fun loadUseSeasonPosters(): Boolean? = loadBoolean(useSeasonPostersKey)
    fun saveUseSeasonPosters(enabled: Boolean) = saveBoolean(useSeasonPostersKey, enabled)
    fun loadUseMoreLikeThis(): Boolean? = loadBoolean(useMoreLikeThisKey)
    fun saveUseMoreLikeThis(enabled: Boolean) = saveBoolean(useMoreLikeThisKey, enabled)
    fun loadUseCollections(): Boolean? = loadBoolean(useCollectionsKey)
    fun saveUseCollections(enabled: Boolean) = saveBoolean(useCollectionsKey, enabled)

    fun exportToSyncPayload(): JsonObject = buildJsonObject {
        loadEnabled()?.let { put(enabledKey, encodeSyncBoolean(it)) }
        loadLanguage()?.let { put(languageKey, encodeSyncString(it)) }
        loadUseTrailers()?.let { put(useTrailersKey, encodeSyncBoolean(it)) }
        loadUseArtwork()?.let { put(useArtworkKey, encodeSyncBoolean(it)) }
        loadUseBasicInfo()?.let { put(useBasicInfoKey, encodeSyncBoolean(it)) }
        loadUseDetails()?.let { put(useDetailsKey, encodeSyncBoolean(it)) }
        loadUseCredits()?.let { put(useCreditsKey, encodeSyncBoolean(it)) }
        loadUseProductions()?.let { put(useProductionsKey, encodeSyncBoolean(it)) }
        loadUseNetworks()?.let { put(useNetworksKey, encodeSyncBoolean(it)) }
        loadUseEpisodes()?.let { put(useEpisodesKey, encodeSyncBoolean(it)) }
        loadUseSeasonPosters()?.let { put(useSeasonPostersKey, encodeSyncBoolean(it)) }
        loadUseMoreLikeThis()?.let { put(useMoreLikeThisKey, encodeSyncBoolean(it)) }
        loadUseCollections()?.let { put(useCollectionsKey, encodeSyncBoolean(it)) }
    }

    fun replaceFromSyncPayload(payload: JsonObject) {
        store.removeAll(syncKeys.map(ProfileScopedKey::of))
        payload.decodeSyncBoolean(enabledKey)?.let(::saveEnabled)
        payload.decodeSyncString(languageKey)?.let(::saveLanguage)
        payload.decodeSyncBoolean(useTrailersKey)?.let(::saveUseTrailers)
        payload.decodeSyncBoolean(useArtworkKey)?.let(::saveUseArtwork)
        payload.decodeSyncBoolean(useBasicInfoKey)?.let(::saveUseBasicInfo)
        payload.decodeSyncBoolean(useDetailsKey)?.let(::saveUseDetails)
        payload.decodeSyncBoolean(useCreditsKey)?.let(::saveUseCredits)
        payload.decodeSyncBoolean(useProductionsKey)?.let(::saveUseProductions)
        payload.decodeSyncBoolean(useNetworksKey)?.let(::saveUseNetworks)
        payload.decodeSyncBoolean(useEpisodesKey)?.let(::saveUseEpisodes)
        payload.decodeSyncBoolean(useSeasonPostersKey)?.let(::saveUseSeasonPosters)
        payload.decodeSyncBoolean(useMoreLikeThisKey)?.let(::saveUseMoreLikeThis)
        payload.decodeSyncBoolean(useCollectionsKey)?.let(::saveUseCollections)
    }
}

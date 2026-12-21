package com.nuvio.app.features.streams

import com.nuvio.app.core.storage.PlatformPreferences
import com.nuvio.app.core.storage.ProfilePreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.decodeSyncBoolean
import com.nuvio.app.core.sync.decodeSyncString
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val legacyDebridStore = PlatformPreferences("nuvio_debrid_settings")

internal object StreamBadgeSettingsStorage : ProfilePreferences("nuvio_stream_badge_settings", legacyDebridStore) {
    private const val streamBadgeRulesKey = "stream_badge_rules"
    private const val showFileSizeBadgesKey = "show_file_size_badges"
    private const val showAddonLogoKey = "show_addon_logo"
    private const val showInPlayerKey = "show_badges_in_player"
    private const val playerBadgeSourceKey = "player_badge_source"
    private const val streamBackgroundModeKey = "stream_background_mode"
    private const val streamBadgePlacementKey = "stream_badge_placement"
    private const val legacyDebridStreamBadgeRulesKey = "debrid_stream_badge_rules"
    private val syncKeys = listOf(streamBadgeRulesKey, showFileSizeBadgesKey, showInPlayerKey, playerBadgeSourceKey, streamBadgePlacementKey, streamBackgroundModeKey)

    fun loadStreamBadgeRules(): String? = loadString(streamBadgeRulesKey)
    fun saveStreamBadgeRules(rules: String) = saveString(streamBadgeRulesKey, rules)
    fun loadShowFileSizeBadges(): Boolean? = loadBoolean(showFileSizeBadgesKey)
    fun saveShowFileSizeBadges(enabled: Boolean) = saveBoolean(showFileSizeBadgesKey, enabled)
    fun loadShowAddonLogo(): Boolean? = loadBoolean(showAddonLogoKey)
    fun saveShowAddonLogo(enabled: Boolean) = saveBoolean(showAddonLogoKey, enabled)
    fun loadShowInPlayer(): Boolean? = loadBoolean(showInPlayerKey)
    fun saveShowInPlayer(enabled: Boolean) = saveBoolean(showInPlayerKey, enabled)
    fun loadPlayerBadgeSource(): String? = loadString(playerBadgeSourceKey)
    fun savePlayerBadgeSource(source: String) = saveString(playerBadgeSourceKey, source)
    fun loadStreamBackgroundMode(): String? = loadString(streamBackgroundModeKey)
    fun saveStreamBackgroundMode(mode: String) = saveString(streamBackgroundModeKey, mode)
    fun loadStreamBadgePlacement(): String? = loadString(streamBadgePlacementKey)
    fun saveStreamBadgePlacement(placement: String) = saveString(streamBadgePlacementKey, placement)

    fun loadLegacyDebridStreamBadgeRules(): String? =
        legacyDebridStore.getString(ProfileScopedKey.of(legacyDebridStreamBadgeRulesKey))

    fun clearLegacyDebridStreamBadgeRules() {
        legacyDebridStore.remove(ProfileScopedKey.of(legacyDebridStreamBadgeRulesKey))
    }

    fun exportToSyncPayload(): JsonObject = buildJsonObject {
        loadStreamBadgeRules()?.let { put(streamBadgeRulesKey, encodeSyncString(it)) }
        loadShowFileSizeBadges()?.let { put(showFileSizeBadgesKey, encodeSyncBoolean(it)) }
        loadShowInPlayer()?.let { put(showInPlayerKey, encodeSyncBoolean(it)) }
        loadPlayerBadgeSource()?.let { put(playerBadgeSourceKey, encodeSyncString(it)) }
        loadStreamBackgroundMode()?.let { put(streamBackgroundModeKey, encodeSyncString(it)) }
        loadStreamBadgePlacement()?.let { put(streamBadgePlacementKey, encodeSyncString(it)) }
    }

    fun replaceFromSyncPayload(payload: JsonObject) {
        store.removeAll(syncKeys.map(ProfileScopedKey::of))
        payload.decodeSyncString(streamBadgeRulesKey)?.let(::saveStreamBadgeRules)
        payload.decodeSyncBoolean(showFileSizeBadgesKey)?.let(::saveShowFileSizeBadges)
        payload.decodeSyncBoolean(showInPlayerKey)?.let(::saveShowInPlayer)
        payload.decodeSyncString(playerBadgeSourceKey)?.let(::savePlayerBadgeSource)
        payload.decodeSyncString(streamBackgroundModeKey)?.let(::saveStreamBackgroundMode)
        payload.decodeSyncString(streamBadgePlacementKey)?.let(::saveStreamBadgePlacement)
    }
}

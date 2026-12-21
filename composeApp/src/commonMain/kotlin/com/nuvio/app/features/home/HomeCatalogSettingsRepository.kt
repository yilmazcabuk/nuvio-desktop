package com.nuvio.app.features.home

import androidx.compose.ui.text.intl.Locale
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.servers.ServerCatalog
import com.nuvio.app.features.servers.ServerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

@Serializable
private data class StoredHomeCatalogPreference(
    val key: String,
    val customTitle: String = "",
    val enabled: Boolean = true,
    val heroSourceEnabled: Boolean = true,
    val order: Int = 0,
)

@Serializable
private data class StoredHomeCatalogSettingsPayload(
    val heroEnabled: Boolean = true,
    val showCatalogType: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val followAddonsOrder: Boolean = false,
    val items: List<StoredHomeCatalogPreference> = emptyList(),
)

private val settingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private fun loadPreferences(): HomePreferences? {
    val payload = HomeCatalogSettingsStorage.loadPayload().orEmpty().trim()
    if (payload.isEmpty()) return null
    val stored = runCatching { settingsJson.decodeFromString<StoredHomeCatalogSettingsPayload>(payload) }
        .getOrElse {
            val legacy = runCatching { settingsJson.decodeFromString<List<StoredHomeCatalogPreference>>(payload) }
            StoredHomeCatalogSettingsPayload(items = legacy.getOrDefault(emptyList()))
        }
    return with(stored) {
        HomePreferences(
            heroEnabled, showCatalogType, hideUnreleasedContent, followAddonsOrder,
            items.map { HomeRowPreference(it.key, it.customTitle, it.enabled, it.heroSourceEnabled, it.order) },
        )
    }
}

private fun savePreferences(settings: HomePreferences) = with(settings) {
    val payload = StoredHomeCatalogSettingsPayload(
        heroEnabled, showCatalogType, hideUnreleasedContent, followAddonsOrder,
        items.map { StoredHomeCatalogPreference(it.key, it.customTitle, it.enabled, it.heroSourceEnabled, it.order) },
    )
    HomeCatalogSettingsStorage.savePayload(settingsJson.encodeToString(payload))
}

val HomeCatalogSettingsRepository: ManageHomeCatalogs = ManageHomeCatalogs(
    dispatcher = Dispatchers.Default,
    load = ::loadPreferences,
    save = ::savePreferences,
    enabledAddons = { AddonRepository.uiState.value.addons.enabledAddons() },
    collections = { CollectionRepository.collections.value },
    locale = { Locale.current.toLanguageTag() },
    revision = { ServerRepository.uiState.value.revision },
    buildCatalogs = ::buildHomeCatalogDefinitions,
    isServerKey = ServerCatalog::isServerKey,
    folderCount = { count -> runBlocking { getString(Res.string.collections_folder_count, count) } },
    refresh = { HomeRepository.applyCurrentSettings() },
    push = { HomeCatalogSettingsSyncService.triggerPush() },
)

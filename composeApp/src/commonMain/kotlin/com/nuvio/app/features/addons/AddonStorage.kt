package com.nuvio.app.features.addons

import com.nuvio.app.core.storage.PreferenceStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object AddonStorage : PreferenceStorage("nuvio_addons") {
    private fun urlKey(profileId: Int) =
        "installed_addon_urls_$profileId"

    private fun stateKey(profileId: Int) =
        "addon_enabled_states_$profileId"

    fun loadInstalledAddonUrls(profileId: Int): List<String> {
        val value = store.getString(urlKey(profileId)) ?: return emptyList()
        return runCatching { Json.decodeFromString<List<String>>(value) }.getOrNull().orEmpty()
    }

    fun saveInstalledAddonUrls(profileId: Int, urls: List<String>) {
        store.putString(urlKey(profileId), Json.encodeToString(urls))
    }

    fun loadAddonEnabledStates(profileId: Int): Map<String, Boolean> {
        val value = store.getString(stateKey(profileId)) ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, Boolean>>(value) }.getOrNull().orEmpty()
    }

    fun saveAddonEnabledStates(profileId: Int, states: Map<String, Boolean>) {
        store.putString(stateKey(profileId), Json.encodeToString(states))
    }
}

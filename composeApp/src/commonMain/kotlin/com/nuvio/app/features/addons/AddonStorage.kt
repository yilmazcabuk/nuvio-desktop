package com.nuvio.app.features.addons

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.isDesktop
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Desktop persists JSON. Mobile clients use one manifest per line with an optional tab and flag. */
internal object AddonStorage : PreferenceStorage("nuvio_addons") {
    private fun urlKey(profileId: Int) =
        if (isDesktop) "installed_addon_urls_$profileId" else "installed_manifest_urls_$profileId"

    private fun stateKey(profileId: Int) =
        if (isDesktop) "addon_enabled_states_$profileId" else "installed_manifest_enabled_states_$profileId"

    fun loadInstalledAddonUrls(profileId: Int): List<String> {
        val value = store.getString(urlKey(profileId)) ?: return emptyList()
        return if (isDesktop) runCatching { Json.decodeFromString<List<String>>(value) }.getOrNull().orEmpty()
        else value.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    fun saveInstalledAddonUrls(profileId: Int, urls: List<String>) {
        store.putString(urlKey(profileId), if (isDesktop) Json.encodeToString(urls) else urls.joinToString("\n"))
    }

    fun loadAddonEnabledStates(profileId: Int): Map<String, Boolean> {
        val value = store.getString(stateKey(profileId)) ?: return emptyMap()
        return if (isDesktop) runCatching { Json.decodeFromString<Map<String, Boolean>>(value) }.getOrNull().orEmpty()
        else value.lineSequence().mapNotNull(::parseEnabledStateLine).toMap()
    }

    fun saveAddonEnabledStates(profileId: Int, states: Map<String, Boolean>) {
        val payload = if (isDesktop) Json.encodeToString(states) else {
            states.entries.joinToString("\n") { (url, enabled) -> "$url\t$enabled" }
        }
        store.putString(stateKey(profileId), payload)
    }
}

internal fun parseEnabledStateLine(line: String): Pair<String, Boolean>? {
    val url = line.substringBefore("\t").trim().takeIf { it.isNotEmpty() } ?: return null
    val flag = line.substringAfter("\t", "true").trim()
    return url to !flag.equals("false", ignoreCase = true)
}

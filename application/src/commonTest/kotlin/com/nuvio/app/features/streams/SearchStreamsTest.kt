package com.nuvio.app.features.streams

import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.debrid.CheckDebridAvailability
import com.nuvio.app.features.debrid.DebridSettings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchStreamsTest {
    @Test
    fun addonFailurePreservesServerResultsAndProgressiveUpdatesAndIsSharedAcrossCollectors() = runTest {
        var calls = 0
        val group = AddonStreamGroup("server", "id", listOf(StreamItem(addonName = "server", addonId = "id")))
        val manifest = AddonManifest("a", "a", "", "1", resources = emptyList(), types = emptyList(), transportUrl = "")
        val plan = StreamSearchPlan(
            "movie", "tt123", null, null,
            streamAddons = listOf(InstalledStreamAddonTarget("a", "a", manifest)),
            serverSources = listOf(ServerSearch("id") { calls++; group }),
            pluginProviderGroups = emptyList(),
            usenetSource = UsenetSearch("key") { flowOf(group.copy(addonId = "u", isLoading = true), group.copy(addonId = "u")) },
            debridConfiguration = "off",
        )
        val queries = SearchStreams(
            this, { 0L }, CheckDebridAvailability({ DebridSettings() }, { _, _ -> null }, { _, _ -> null }),
            loadAddon = { _, _, _ -> error("failed") },
            execute = { _, _, _, _, _ -> error("no plugin") },
            scraperFailure = { "error" },
        )
        repeat(2) {
            val groups = queries.search(1, plan, false).toList().map { (it as StreamLoadCompletion.Addon).group }
            assertEquals("failed", groups.single { it.addonId == "a" }.error)
            assertEquals(group, groups.single { it.addonId == "id" })
            assertEquals(listOf(true, false), groups.filter { it.addonId == "u" }.map { it.isLoading })
        }
        assertEquals(1, calls)
        queries.clear()
    }
}

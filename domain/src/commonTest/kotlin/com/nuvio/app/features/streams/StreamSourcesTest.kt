package com.nuvio.app.features.streams

import com.nuvio.app.features.plugins.PluginScraper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreamSourcesTest {
    private fun scraper(id: String) = PluginScraper(
        id, "https://example.test/manifest.json", id, "", "1", id, listOf("movie"), true, true, code = "",
    )

    @Test
    fun groupedProgressReportsFirstFailureOnlyWhenAllScrapersAreEmpty() {
        val providers = listOf(scraper("z"), scraper("a")).groupPluginProviders(emptyList(), true) { "unknown" }
        val provider = providers.single()
        assertEquals("example.test", provider.addonName)
        assertEquals(listOf("a", "z"), provider.scrapers.map { it.id })
        val progress = PluginGroupProgress(providers)
        val group = AddonStreamGroup(provider.addonName, provider.addonId, emptyList(), isLoading = true)
        val add = progress.accept(StreamLoadCompletion.PluginScraper(group.addonId, emptyList(), "first"))
        assertTrue(add(group).isLoading)
        assertNull(add(group).error)
        val finish = progress.accept(StreamLoadCompletion.PluginScraper(group.addonId, emptyList(), "second"))
        assertEquals("first", finish(group).error)
        assertFalse(finish(group).isLoading)
        assertNull(finish(group.copy(streams = listOf(StreamItem(addonId = "a", addonName = "A")))).error)
    }

    @Test
    fun manualSelectionAlwaysWinsAndRegexRequiresValidContent() {
        assertFalse(shouldStartDirectPlayback(true, StreamAutoPlayMode.FIRST_STREAM, "", "known"))
        assertTrue(shouldStartDirectPlayback(false, StreamAutoPlayMode.MANUAL, "", "known"))
        assertFalse(shouldStartDirectPlayback(false, StreamAutoPlayMode.REGEX_MATCH, "bad[", "known"))
        assertTrue(shouldStartDirectPlayback(false, StreamAutoPlayMode.REGEX_MATCH, "1080p", null))
    }
}

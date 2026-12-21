package com.nuvio.app.features.plugins

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class LoadPluginScrapersTest {
    private data class Scraper(
        override val id: String,
        override val filename: String = "$id.js",
        override val enabled: Boolean = true,
        override val supportedPlatforms: List<String>? = null,
        override val disabledPlatforms: List<String>? = null,
    ) : ScraperDefinition

    @Test
    fun filtersByPlatformAndPreservesRemainingDownloadsAfterAnError() = runTest {
        val fetched = mutableListOf<String>()
        val saved = mutableListOf<String>()
        val loaded = loadPluginScrapers(
            manifestUrl = "https://host/manifest.json?query",
            definitions = listOf(
                Scraper("other", supportedPlatforms = listOf("ios")),
                Scraper("excluded", disabledPlatforms = listOf("DESKTOP")),
                Scraper("missing"),
                Scraper("kept", "https://cdn/file", enabled = false),
            ),
            platformTags = setOf("desktop"),
            previous = emptyMap(),
            fetch = { url ->
                fetched.add(url)
                if ("missing" in url) error("Missing")
                "content"
            },
            cache = { id, _ -> saved.add(id) },
        )
        assertEquals(listOf("https://host/missing.js", "https://cdn/file"), fetched)
        assertEquals(listOf("https://host/manifest.json?query:kept"), saved)
        assertFalse(loaded.single().enabled)
    }
}

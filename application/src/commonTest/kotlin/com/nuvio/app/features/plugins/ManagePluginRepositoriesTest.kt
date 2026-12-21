package com.nuvio.app.features.plugins

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManagePluginRepositoriesTest {
    private val url = "https://example.test/manifest.json"
    private val scraper = PluginScraper("s", url, "test", "", "1", "script", listOf("movie"), true, true, code = "")

    @Test
    fun restoresWithOneRefreshAndRetainsRepositoryType() = runTest {
        val state = MutableStateFlow(PluginsUiState())
        var calls = 0
        val manager = ManagePluginRepositories(
            this, state,
            fetch = { source, _ ->
                calls++
                PluginRepositoryItem(source, "updated") to listOf(scraper)
            },
            message = { it.name }, persist = {}, push = {},
        )
        val repo = PluginRepositoryItem(url, "old", repoType = "type")
        manager.restore(listOf(repo, repo), now = 1L)
        manager.refresh(url, false)
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals("type", state.value.repositories.single().repoType)
        assertEquals(listOf(scraper), state.value.scrapers)
        assertEquals(AddPluginRepositoryResult.Error("DUPLICATE"), manager.install("example.test"))
        manager.remove(url)
        assertTrue(state.value.scrapers.isEmpty())
    }

    @Test
    fun onlyEnabledRepositoriesExecuteAndTestsIgnoreSearchPause() = runTest {
        val repo = PluginRepositoryItem(url, "provider", enabled = false)
        val state = MutableStateFlow(PluginsUiState(repositories = listOf(repo), scrapers = listOf(scraper)))
        val pauses = mutableListOf<Boolean>()
        val runner = RunPluginScraper(
            state, missing = { "missing" }, resolveId = { _, _ -> null },
            run = { _, _, _, _, _, pause -> pauses += pause; emptyList() },
        )
        assertTrue(runner.test("s").isFailure)
        state.value = state.value.copy(repositories = listOf(repo.copy(enabled = true)))
        assertTrue(runner.test("s").isSuccess)
        runner.execute(scraper, "tt123", "movie", null, null)
        assertEquals(listOf(false, true), pauses)
        assertFalse(state.value.withScraperEnabled("s", false).scrapers.single().enabled)
    }
}

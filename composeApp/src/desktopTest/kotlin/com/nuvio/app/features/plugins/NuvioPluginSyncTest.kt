package com.nuvio.app.features.plugins

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class NuvioPluginSyncTest {
    @Test
    fun disabledPluginRetainsItsTypeInStorageAndReplacementRequests() {
        val row = Json.decodeFromString<PluginRow>(
            """{"url":"https://plugins.example/manifest.json","name":"Demo","repo_type":"js","enabled":false}""",
        )
        val repo = row.toRepositoryItem(row.url, PluginRepositoryItem(row.url, "Demo"))
        val stored = PluginsUiState(repositories = listOf(repo)).toStoredPluginsState()
        val restored = Json.decodeFromString<StoredPluginsState>(Json.encodeToString(stored)).repositories.single()
        assertFalse(restored.enabled)
        assertEquals("js", restored.repoType)
        assertEquals(row, repo.toPluginRow(0))
    }
}

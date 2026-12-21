package com.nuvio.app.features.home

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManageHomeCatalogsTest {
    @Test
    fun remotePreferencesRetainLocalHeroSelectionAndDoNotPushBack() = runTest {
        val writes = mutableListOf<HomePreferences>()
        var pushes = 0
        val settings = ManageHomeCatalogs(
            dispatcher = StandardTestDispatcher(testScheduler),
            load = { HomePreferences(items = listOf(HomeRowPreference("addon:movie:top", heroSourceEnabled = false))) },
            save = { writes += it },
            enabledAddons = { emptyList() },
            collections = { emptyList() },
            locale = { "en" },
            revision = { 0 },
            buildCatalogs = { emptyList() },
            isServerKey = { false },
            folderCount = Int::toString,
            refresh = {},
            push = { pushes++ },
        )
        settings.applyFromRemote(
            SyncHomeCatalogPayload(
                hideUnreleasedContent = true,
                items = listOf(SyncCatalogItem("addon", "movie", "top", customTitle = "Popular")),
            ),
        )
        assertTrue(settings.snapshot().hideUnreleasedContent)
        assertEquals("Popular", writes.last().items.single().customTitle)
        assertFalse(writes.last().items.single().heroSourceEnabled)
        assertEquals(0, pushes)
        settings.setHideUnreleasedContent(false)
        assertEquals(1, pushes)
        assertFalse(settings.exportToSyncPayload().hideUnreleasedContent)
    }
}

package com.nuvio.app.features.membership

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class LoadProfileBackgroundsTest {
    private class Assets : ProfileBackgroundAssets {
        val selected = BackgroundAsset("one", "First", "landscape", "portrait", 1)
        val other = BackgroundAsset("two", "Second", "landscape", null, 1)
        val downloads = mutableListOf<Pair<String, Boolean>>()
        var onFetch: () -> Unit = {}
        var saved = false
        override fun loadCatalog() = listOf(selected)
        override fun saveCatalog(items: List<BackgroundAsset>) { saved = true }
        override suspend fun publicCatalog(server: ServerConfiguration) = error("unexpected public request")
        override suspend fun memberCatalog(): List<BackgroundAsset> {
            onFetch()
            return listOf(other, selected.copy(assetVersion = 2))
        }
        override fun cachedImage(asset: BackgroundAsset, portrait: Boolean) =
            if (asset.assetVersion == 1 && asset.id == "one") byteArrayOf(1) else null
        override fun saveImage(asset: BackgroundAsset, portrait: Boolean, bytes: ByteArray) = Unit
        override suspend fun download(asset: BackgroundAsset, portrait: Boolean): ByteArray {
            downloads += asset.id to portrait
            if (portrait) error("missing portrait")
            return byteArrayOf(asset.assetVersion.toByte())
        }
    }

    private val legacy = ServerConfiguration("url", "key", ServerCapabilities(true, false), false)

    @Test
    fun selectedAssetIsPublishedImmediatelyAndRefreshFallsBackToLandscapeBeforePreloading() = runTest {
        val assets = Assets()
        val loader = LoadProfileBackgrounds(this, { legacy }, { it.backendUrl }, assets, { _, _ -> })
        loader.loadSelectedAndPreload("one", portrait = true)
        assertContentEquals(byteArrayOf(1), loader.catalog.value.single().portraitImageBytes)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("one" to true, "one" to false, "two" to false), assets.downloads)
        assertContentEquals(byteArrayOf(2), loader.catalog.value.last().portraitImageBytes)
    }

    @Test
    fun ignoresMemberCatalogThatCompletesAfterServerChange() = runTest {
        var server = legacy
        val assets = Assets().apply { onFetch = { server = server.copy(backendUrl = "new") } }
        val loader = LoadProfileBackgrounds(this, { server }, { it.backendUrl }, assets, { _, _ -> })
        loader.ensureLoaded()
        yield()
        assertEquals(1, loader.catalog.value.single().assetVersion)
        assertTrue(!assets.saved)
    }
}

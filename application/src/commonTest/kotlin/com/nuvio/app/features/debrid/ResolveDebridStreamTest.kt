package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamDebridCacheState
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ResolveDebridStreamTest {
    private val settings = DebridSettings(enabled = true, providerApiKeys = mapOf(DebridProviders.TORBOX_ID to "key"))
    private val item = StreamItem(infoHash = "abc", addonId = "addon:test", addonName = "Test")

    @Test fun concurrentConsumersShareAResolutionAndForceRefreshReplacesIt() = runTest {
        var calls = 0
        var now = 0L
        val resolver = ResolveDebridStream(
            scope = this, epochMs = { now }, snapshot = { settings },
            providerAvailable = { true },
            resolveClient = { _, _, _, _, _ -> error("Unexpected client resolve") },
            isCached = { _, _ -> true },
            resolveTorrent = { _, _, _, _, _, _ ->
                delay(50)
                DirectDebridResolveResult.Success("link-${++calls}", "file", 23)
            },
        )
        val first = async { resolver.resolve(item, 1, 2) }
        val second = async { resolver.resolve(item, 1, 2) }
        assertEquals(first.await(), second.await())
        assertEquals(1, calls)
        assertEquals("link-1", resolver.cachedPlayableStream(item, 1, 2)?.url)
        assertNull(resolver.cachedPlayableStream(item, 1, 3))
        resolver.resolve(item, 1, 2, forceRefresh = true)
        assertEquals("link-2", resolver.cachedPlayableStream(item, 1, 2)?.url)
        now = 15 * 60_000L + 1
        assertNull(resolver.cachedPlayableStream(item, 1, 2))
    }

    @Test fun cacheChecksDeduplicateHashesAndReportMissesSeparatelyFromErrors() = runTest {
        val input = listOf(AddonStreamGroup("Test", "addon:test", listOf(item, item.copy(infoHash = "ABC"))))
        var offline = false
        val check = CheckDebridAvailability(
            snapshot = { settings },
            checkOne = { _, _ -> null },
            checkCached = { _, hashes ->
                assertEquals(listOf("abc"), hashes)
                if (offline) null else emptyMap()
            },
        )
        suspend fun states() = check.annotateCachedAvailability(input).single().streams.map { it.debridCacheStatus?.state }
        assertEquals(List(2) { StreamDebridCacheState.NOT_CACHED }, states())
        offline = true
        assertEquals(List(2) { StreamDebridCacheState.UNKNOWN }, states())
    }
}

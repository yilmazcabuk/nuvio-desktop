package com.nuvio.app.features.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LoadCollectionAnimationTest {
    private class Cache(var value: String?) : CollectionAnimationCache {
        val events = mutableListOf<String>()
        override fun read(url: String) = value?.encodeToByteArray()
        override fun discard(url: String) {
            events += "discard"
            value = null
        }
        override fun store(url: String, bytes: ByteArray) {
            events += "store"
            value = bytes.decodeToString()
        }
    }

    private fun loader(cache: Cache, download: suspend (String) -> ByteArray?) =
        LoadCollectionAnimation(
            cache = cache,
            download = download,
            decode = { bytes -> bytes.decodeToString().takeUnless { it == "corrupt" } },
            isAnimated = { it != "still" },
        )

    @Test
    fun corruptCacheIsReplacedAndTheNextLoadUsesLocalBytes() = runTest {
        val cache = Cache("corrupt")
        var downloads = 0
        val load = loader(cache) {
            downloads++
            "animated".encodeToByteArray()
        }
        repeat(2) { assertEquals("animated", load("card")) }
        assertEquals(1, downloads)
        assertEquals(listOf("discard", "store"), cache.events)
    }

    @Test
    fun stillImageIsRecognizedWithoutKeepingItsBytesOrDownloadingAgain() = runTest {
        val cache = Cache("still")
        val load = loader(cache) { error("unexpected download") }
        assertEquals("still", load("card"))
        assertEquals(listOf("discard"), cache.events)
    }

    @Test
    fun invalidDownloadsAreRetryableAndCancellationPropagates() = runTest {
        val cache = Cache(null)
        val load = loader(cache) { "corrupt".encodeToByteArray() }
        assertNull(load("card"))
        assertNull(cache.value)
        val cancelled = loader(cache) { throw CancellationException() }
        assertFailsWith<CancellationException> { cancelled("card") }
    }
}

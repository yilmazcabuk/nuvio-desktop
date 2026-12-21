package com.nuvio.app.features.simkl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class SynchronizeSimklTest {
    private class Feed : SimklCatalogSource<String, Int, String> {
        val calls = mutableListOf<String>()
        var stamp = "one"
        var cancel = false
        override suspend fun activities() = stamp.also { calls += "activities" }
        override fun watermark(activities: String) = activities
        override fun versions(activities: String) =
            SimklCatalogVersions(listOf(activities), listOf(activities), listOf("stable"))
        override suspend fun initialEntries() = listOf("a1", "a2", "b1").also { calls += "all" }
        override suspend fun changes(since: String) = listOf("a3", "c1").also { calls += since }
        override suspend fun currentIds(): List<String> {
            if (cancel) throw CancellationException()
            calls += "ids"
            return listOf("a", "c")
        }
        override suspend fun playback() = listOf(1).also { calls += "playback" }
        override fun mergePlayback(fetched: List<Int>, held: List<Int>) = fetched + held
    }

    @Test
    fun bootstrapThenActivityDeltaThenAuthoritativeRemovalPreservesUnchangedPlayback() = runTest {
        val feed = Feed()
        var time = 1L
        val sync = SynchronizeSimkl(
            feed, SimklCatalogEntries({ it.take(1) }, naturalOrder()), { time }, { it },
        )
        val initial = sync.synchronize(SimklCatalogState(false, null, null, emptyList(), emptyList(), null, null))
        assertEquals(listOf("a1", "b1"), initial.entries)
        time++
        val unchanged = sync.synchronize(initial)
        assertEquals(initial.copy(checkedAt = 2L), unchanged)
        feed.stamp = "two"
        val next = sync.synchronize(unchanged)
        assertEquals(listOf("a3", "c1"), next.entries)
        assertEquals(listOf("all", "playback", "activities", "activities", "activities", "one", "ids"), feed.calls)
        feed.stamp = "three"
        feed.cancel = true
        assertFailsWith<CancellationException> { sync.synchronize(next) }
        assertEquals("two", next.watermark)
    }
}

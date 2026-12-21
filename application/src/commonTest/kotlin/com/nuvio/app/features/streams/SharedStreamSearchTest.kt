package com.nuvio.app.features.streams

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedStreamSearchTest {
    private val key = StreamSearchKey(1, "series", "title", 2, 3, "configuration")

    @Test
    fun pendingSearchReplaysAndSharesAllSourceResults() = runTest {
        val searches = SharedStreamSearch<String>(this, { 1L }, { true })
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var loads = 0
        val flow = searches.search(key, {
            loads++
            listOf(StreamSearchTask { emit ->
                emit("one")
                started.complete(Unit)
                release.await()
                emit("two")
            })
        }, forceRefresh = false)
        val first = async { flow.toList() }
        started.await()
        val second = async { flow.toList() }
        release.complete(Unit)
        assertEquals(listOf("one", "two"), first.await())
        assertEquals(first.await(), second.await())
        assertEquals(first.await(), flow.toList())
        assertEquals(1, loads)
    }

    @Test
    fun emptyExpiredReconfiguredAndForcedSearchesRunAgain() = runTest {
        var clock = 0L
        var count = 0
        val searches = SharedStreamSearch<Int>(this, { clock }, { it > 1 })
        suspend fun search(request: StreamSearchKey = key, force: Boolean = false) =
            searches.search(request, { listOf(StreamSearchTask { it(++count) }) }, force).toList().single()
        assertEquals(1, search())
        assertEquals(2, search())
        assertEquals(2, search())
        clock += 15 * 60_000L
        assertEquals(3, search())
        assertEquals(4, search(force = true))
        assertEquals(5, search(key.copy(sourceConfiguration = "new")))
        assertEquals(6, search())
        assertEquals(7, search(key.copy(profileId = 2)))
        assertEquals(8, search())
    }

    @Test
    fun invalidationEndsSubscribersAndCancelsSourceWork() = runTest {
        val searches = SharedStreamSearch<String>(this, { 1L }, { true })
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val collector = async {
            searches.search(key, {
                listOf(StreamSearchTask { emit ->
                    emit("partial")
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                })
            }, false).toList()
        }
        started.await()
        searches.clear()
        stopped.await()
        assertEquals(listOf("partial"), collector.await())
    }
}

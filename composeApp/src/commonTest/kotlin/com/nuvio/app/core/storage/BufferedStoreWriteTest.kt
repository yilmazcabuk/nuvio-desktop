package com.nuvio.app.core.storage

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class BufferedStoreWriteTest {
    @Test
    fun concurrentTransfersShareOnePeriodicCheckpointEvenDuringContinuousProgress() = runTest {
        val writes = mutableListOf<Pair<Int, Int>>()
        val buffer = BufferedStoreWrite<Pair<Int, Int>>(this, 5_000) { writes += it }
        repeat(10) { second ->
            buffer.schedule(second to second)
            buffer.schedule(second to second + 1)
            advanceTimeBy(1_000)
            runCurrent()
        }
        assertEquals(listOf(4 to 5, 9 to 10), writes)
    }

    @Test
    fun statusChangeSupersedesProgressAndProfileSwitchFlushesOnlyTheOldProfile() = runTest {
        val writes = mutableListOf<String>()
        val buffer = BufferedStoreWrite<String>(this, 5_000) { writes += it }
        buffer.schedule("old:progress")
        advanceTimeBy(2_000)
        buffer.flush("old:completed")
        buffer.schedule("old:other transfer")
        buffer.flush()
        buffer.schedule("new:progress")
        advanceTimeBy(3_500)
        assertEquals(listOf("old:completed", "old:other transfer"), writes)
        advanceUntilIdle()
        assertEquals("new:progress", writes.last())
        assertEquals(3, writes.size)
    }

    @Test
    fun signOutCancelsThePendingSaveAndQuitFlushesTheLastResizeOnce() = runTest {
        val writes = mutableListOf<String>()
        val buffer = BufferedStoreWrite<String>(this, 300) { writes += it }
        buffer.schedule("discard me")
        runCurrent()
        buffer.discard()
        advanceUntilIdle()
        repeat(100) { buffer.schedule("size $it") }
        buffer.flush()
        buffer.flush()
        advanceUntilIdle()
        assertEquals(listOf("size 99"), writes)
    }
}

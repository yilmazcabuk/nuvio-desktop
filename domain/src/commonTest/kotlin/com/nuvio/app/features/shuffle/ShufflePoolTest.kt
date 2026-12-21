package com.nuvio.app.features.shuffle

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ShufflePoolTest {
    @Test
    fun filtersDuplicateAndWatchedEpisodesAndAvoidsAnImmediateRepeat() {
        val pool = ShufflePool("show", listOf(0, 1, 1, 2, 3), setOf(1 to 2), { 1 to it }, Int::toString, Random(1))
        val first = pool.pick(false)
        val second = pool.pick(false)
        assertEquals(setOf(1, 3), setOf(first, second))
        assertNotEquals(second, pool.pick(false))
    }
}

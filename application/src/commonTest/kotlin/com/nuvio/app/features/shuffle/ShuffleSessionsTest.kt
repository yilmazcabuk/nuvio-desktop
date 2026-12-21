package com.nuvio.app.features.shuffle

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ShuffleSessionsTest {
    @Test
    fun retainsSelectionsPerVisitAndSharesHistoryAcrossRefreshes() {
        val sessions = ShuffleSessions<Int>()
        fun select(visit: Long): Int? {
            val pool = ShufflePool("show", listOf(1, 2), emptySet(), { 1 to it }, Int::toString, Random(1))
            return sessions.select(1, "show", pool, false, ShuffleSurface.HOME, visit = visit)
        }
        val first = select(1)
        assertEquals(first, select(1))
        assertNotEquals(first, select(2))
    }
}

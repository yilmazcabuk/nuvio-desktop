package com.nuvio.app.features.watchprogress

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgressDeltaPolicyTest {
    @Test
    fun dirtyEntriesSurviveOlderUpsertsAndDeletesUntilAcknowledged() {
        fun decide(operation: String, remote: Int?) = decideProgressDelta(5, operation, true, { remote }) { a, b -> a > b }
        assertEquals(WatchProgressDeltaDecisionType.PRESERVE_LOCAL, decide("delete", null).type)
        assertEquals(WatchProgressDeltaDecisionType.PRESERVE_LOCAL, decide("upsert", 4).type)
        assertTrue(decide("upsert", 5).clearsDirtyProgress)
        assertEquals(6, decide("upsert", 6).updatedEntry)
    }
}

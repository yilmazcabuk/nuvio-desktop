package com.nuvio.app.features.simkl

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PollSimklPinTest {
    @Test
    fun checksDeadlineAfterWaitingAndDropsALateResponseForAReplacedCode() = runTest {
        var now = 0L
        val expired = pollSimklPin(1, { true }, { 1L }, { now++ }, { error("expired") }, {})
        assertEquals(SimklPinPollResult.Gone, expired)
        var current = true
        val replaced = pollSimklPin(1, { current }, { 1L }, { 0L }, {
            current = false
            SimklPinPollResult.Authorized("old")
        }, {})
        assertNull(replaced)
    }
}

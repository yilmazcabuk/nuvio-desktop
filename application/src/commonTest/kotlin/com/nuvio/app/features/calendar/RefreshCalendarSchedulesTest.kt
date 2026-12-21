package com.nuvio.app.features.calendar

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RefreshCalendarSchedulesTest {
    @Test
    fun boundsConcurrencyPreservesOrderAndStopsAtProfileChange() = runTest {
        var active = 0
        var peak = 0
        val saved = mutableListOf<String>()
        val refresh = RefreshCalendarSchedules { target ->
            peak = maxOf(peak, ++active)
            delay(10L - target.contentId.toLong())
            active--
            target.contentId
        }
        val targets = (1..8).map { CalendarTarget(it.toString(), "series", "", null, null, null) }
        val complete = refresh.run(targets, { saved.isEmpty() }) { batch -> saved += batch.map { it.second } }

        assertFalse(complete)
        assertEquals(3, peak)
        assertEquals((1..6).map { it.toString() }, saved)
    }
}

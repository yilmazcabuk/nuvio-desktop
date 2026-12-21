package com.nuvio.app.core.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpisodeReleaseCalendarTest {
    private val calendar = EpisodeReleaseCalendar(
        localDateAtEpochMs = { isoDateFromEpochDay((it - 7 * 3_600_000L).floorDiv(86_400_000L)) },
        localDateTimeToEpochMs = { parseZonedIsoDateTimeToEpochMs("${it}-07:00") },
    )

    @Test
    fun zoneLessTimestampUsesViewerTimeZone() {
        assertEquals(
            calendar.epochMs("2026-07-15T23:00:00.123Z"),
            calendar.epochMs("2026-07-15T16:00:00.123456"),
        )
    }

    @Test
    fun zonedTimestampUsesViewerLocalCalendarDate() {
        assertEquals(
            "2026-07-15",
            calendar.localDate("2026-07-16T00:00:00.000Z"),
        )
    }

    @Test
    fun plainDateIsPreservedWithoutViewerTimezoneConversion() {
        assertEquals(
            "2026-07-16",
            calendar.localDate("2026-07-16"),
        )
    }

    @Test
    fun zonedReleaseStaysUnavailableUntilExactInstant() {
        val exact = requireNotNull(calendar.epochMs("2026-07-15T15:00:00Z"))

        assertFalse(calendar.hasAired("2026-07-15T15:00:00Z", exact - 1L)!!)
        assertTrue(calendar.hasAired("2026-07-15T15:00:00Z", exact)!!)
    }

    @Test
    fun dateOnlyReleaseStartsAtUtcMidnight() {
        val utcMidnight = requireNotNull(calendar.epochMs("2026-07-15T00:00:00Z"))

        assertEquals(utcMidnight, calendar.epochMs("2026-07-15"))
        assertFalse(calendar.hasAired("2026-07-15", utcMidnight - 1L)!!)
        assertTrue(calendar.hasAired("2026-07-15", utcMidnight)!!)
    }

    @Test
    fun offsetTimestampResolvesToSameInstant() {
        assertEquals(
            calendar.epochMs("2026-07-15T23:00:00Z"),
            calendar.epochMs("2026-07-16T01:00:00+02:00"),
        )
    }

    @Test
    fun invalidAndMissingValuesRemainUnknown() {
        assertNull(calendar.localDate("not-a-date"))
        assertNull(calendar.epochMs(null))
        assertNull(calendar.hasAired("not-a-date", 0L))
    }

    @Test
    fun countdownUsesViewerLocalDateForZonedTimestamp() {
        assertEquals(
            0,
            calendar.daysUntil("2026-07-15", "2026-07-16T00:00:00Z"),
        )
    }

    @Test
    fun localDateParsesVariousFormats() {
        assertEquals("2026-05-23", calendar.localDate("2026-05-23T12:00:00Z"))
        assertEquals("2026-05-23", calendar.localDate(" 2026-05-23 "))
        assertEquals(null, calendar.localDate("2026-5-23"))
        assertEquals(null, calendar.localDate("2026-5-9"))
        assertEquals(null, calendar.localDate("2026-05"))
        assertEquals(null, calendar.localDate("invalid"))
        assertEquals(null, calendar.localDate(null))
    }

    @Test
    fun daysUntilCalculatesCorrectOffset() {
        assertEquals(0, calendar.daysUntil("2026-05-23", "2026-05-23"))
        assertEquals(1, calendar.daysUntil("2026-05-23", "2026-05-24"))
        assertEquals(7, calendar.daysUntil("2026-05-23", "2026-05-30"))
        assertEquals(-3, calendar.daysUntil("2026-05-23", "2026-05-20"))
        assertEquals(null, calendar.daysUntil("invalid", "2026-05-23"))
        assertEquals(null, calendar.daysUntil("2026-05-23", null))
    }

    @Test
    fun isoEpochDayHandlesLeapYearsAndStandardCalculations() {
        // Epoch reference (1970-01-01 is epoch day 0)
        assertEquals(0L, isoEpochDay("1970-01-01"))
        assertEquals(20596L, isoEpochDay("2026-05-23"))
        // Leap year: 2024-02-29
        assertEquals(19782L, isoEpochDay("2024-02-29"))
        assertEquals(19783L, isoEpochDay("2024-03-01"))
        // Non-leap year: 2023-02-28
        assertEquals(19416L, isoEpochDay("2023-02-28"))
        assertEquals(19417L, isoEpochDay("2023-03-01"))
    }
}

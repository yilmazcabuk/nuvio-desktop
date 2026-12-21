package com.nuvio.app.features.details

import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PersonCreditsTest {
    @Test
    fun ageUsesTheActualBirthdayAndStopsAtDeath() {
        assertEquals(25, personAge("2000-09-01", null, "2026-08-31"))
        assertEquals(26, personAge("2000-09-01", null, "2026-09-01"))
        assertEquals(18, personAge("2000-09-01", "2019-05-02", "2026-09-01"))
        assertNull(personAge("2001-02-29", null, "2026-09-01"))
    }

    @Test
    fun todayIsReleasedAndUndatedCreditsStillCount() {
        val film = MetaPreview("1", "movie", "Film", rawReleaseDate = "2026-09-01")
        val show = film.copy(id = "2", type = "series", rawReleaseDate = "2026-09-02")
        val credits = PersonCredits(listOf(film, film.copy(id = "3", rawReleaseDate = null)), listOf(show, film))
        assertEquals(3, credits.count)
        assertEquals(listOf(film), credits.released("2026-09-01"))
        assertEquals(listOf(show), credits.upcoming("2026-09-01"))
    }
}

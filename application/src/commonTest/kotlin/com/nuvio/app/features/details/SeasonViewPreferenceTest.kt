package com.nuvio.app.features.details

import kotlin.test.Test
import kotlin.test.assertEquals

class SeasonViewPreferenceTest {
    @Test
    fun onlyAnExplicitToggleChangesTheStoredPreference() {
        var stored = "unknown"
        val preference = SeasonViewPreference(
            read = { SeasonViewMode.parse(stored) },
            save = { stored = SeasonViewMode.persist(it) },
        )
        assertEquals(SeasonViewMode.Posters, preference.current())
        assertEquals("unknown", stored)
        assertEquals(SeasonViewMode.Text, preference.toggle(preference.current()))
        assertEquals("text", stored)
        assertEquals(SeasonViewMode.Text, preference.current())
        assertEquals(SeasonViewMode.Posters, preference.toggle(preference.current()))
        assertEquals("posters", stored)
    }
}

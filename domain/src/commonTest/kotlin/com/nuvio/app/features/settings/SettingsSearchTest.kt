package com.nuvio.app.features.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsSearchTest {
    private data class Setting(override val searchableText: String) : SearchableSetting

    @Test
    fun allWordsMustMatchRegardlessOfOrder() {
        val entries = listOf(Setting("player speed"), Setting("player subtitle speed"), Setting("subtitle"))
        assertEquals(listOf(entries[1]), settingsSearchResults(" SuBtitle   PLAYER ", entries))
        assertEquals(emptyList(), settingsSearchResults("  ", entries))
    }
}

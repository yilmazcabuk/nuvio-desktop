package com.nuvio.app.core.storage

import com.nuvio.app.features.profiles.MAX_PROFILES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ClearLocalAccountTest {
    @Test
    fun stopsWritersBeforeWipingAndClearsEnrichmentInsideTheWriteLockEvenOnFailure() {
        val events = mutableListOf<String>()
        val clear = ClearLocalAccount(
            removeTrackingProfiles = { assertEquals(1..MAX_PROFILES, it) },
            cancelAccountSync = { events += "account" },
            stopSourceTransitions = { events += "source" },
            stopSettingsSync = { events += "settings" },
            clearEnrichment = { events += "cache" },
            clearProgress = { events += "progress" },
            clearWatched = { events += "watched" },
            withLibraryWritesStopped = { action ->
                events += "lock"
                try {
                    action()
                } finally {
                    events += "unlock"
                }
            },
            wipeStorage = { error("device unavailable") },
            resetRepositories = { events += "reset" },
        )
        assertFailsWith<IllegalStateException> { clear() }
        assertEquals(
            listOf("account", "source", "settings", "cache", "progress", "watched", "lock", "cache", "unlock"),
            events,
        )
    }
}

package com.nuvio.app.core.storage

import com.nuvio.app.features.profiles.MAX_PROFILES

/** Stop writers before touching stored data. The enrichment cache can repopulate during shutdown. */
class ClearLocalAccount(
    private val removeTrackingProfiles: (IntRange) -> Unit,
    private val cancelAccountSync: () -> Unit,
    private val stopSourceTransitions: () -> Unit,
    private val stopSettingsSync: () -> Unit,
    private val clearEnrichment: () -> Unit,
    private val clearProgress: () -> Unit,
    private val clearWatched: () -> Unit,
    private val withLibraryWritesStopped: (() -> Unit) -> Unit,
    private val wipeStorage: () -> Unit,
    private val resetRepositories: () -> Unit,
) {
    operator fun invoke() {
        removeTrackingProfiles(1..MAX_PROFILES)
        cancelAccountSync()
        stopSourceTransitions()
        stopSettingsSync()
        clearEnrichment()
        clearProgress()
        clearWatched()
        withLibraryWritesStopped { wipeAccountStorage(wipeStorage, clearEnrichment) }
        resetRepositories()
    }
}

fun wipeAccountStorage(wipeStorage: () -> Unit, clearEnrichment: () -> Unit) {
    try {
        wipeStorage()
    } finally {
        clearEnrichment()
    }
}

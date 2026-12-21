package com.nuvio.app.features.autosync

import com.nuvio.app.core.storage.ProfilePreferences
import com.nuvio.app.isIos

internal fun installAutoSyncPreferences() = AutoSyncPreferencesStorage.install()

internal object AutoSyncPreferencesStorage : ProfilePreferences("nuvio_autosync_settings") {
    private const val preferredSubtitleAutoSyncOnStartKey = "preferred_subtitle_auto_sync_on_start"
    private const val aggressiveModeKey = "auto_sync_aggressive_mode"
    private const val syncToleranceMsKey = "auto_sync_tolerance_ms"
    private var installed = false

    override fun onInitialized() = install()

    fun install() {
        // iOS creates multiple Compose view controllers during a single session.
        if (isIos && installed) return
        installed = true
        AutoSyncPreferencesRepository.installPersistence(
            load = { loadBoolean(preferredSubtitleAutoSyncOnStartKey) },
            save = { saveBoolean(preferredSubtitleAutoSyncOnStartKey, it) },
            loadAggressiveMode = { loadBoolean(aggressiveModeKey) },
            saveAggressiveMode = { saveBoolean(aggressiveModeKey, it) },
            loadSyncToleranceMs = { loadInt(syncToleranceMsKey) },
            saveSyncToleranceMs = { saveInt(syncToleranceMsKey, it) },
        )
    }
}

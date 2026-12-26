package com.nuvio.app.features.player

/** Replacement also clears missing values. Import-only settings survive a missing value. */
enum class PlayerSettingSync {
    REPLACE, LOCAL, IMPORT_ONLY, CLEAR_ONLY;

    val export: Boolean get() = this == REPLACE
    val restore: Boolean get() = this == REPLACE || this == IMPORT_ONLY
    val clearBeforeRestore: Boolean get() = this == REPLACE || this == CLEAR_ONLY
}

object PlayerPreferencePolicy {
    // Buffer settings reset on replacement even though they are never uploaded.
    val bufferSync = PlayerSettingSync.CLEAR_ONLY
    val externalAppSync = PlayerSettingSync.LOCAL
    val externalSkipSegmentsSync = PlayerSettingSync.REPLACE
    val introSubmitSync = PlayerSettingSync.IMPORT_ONLY
    val desktopSubtitleSync = PlayerSettingSync.REPLACE

    /** Ignore forced flags without a track selection. */
    fun selectedTracks(preference: PersistedPlayerTrackPreference): PersistedPlayerTrackPreference? {
        val empty = PersistedPlayerTrackPreference(
            subtitleIsForced = preference.subtitleIsForced,
            secondarySubtitleIsForced = preference.secondarySubtitleIsForced,
        )
        return preference.takeUnless { it == empty }
    }
}

fun boundedAudioDelayMs(delayMs: Int): Int = delayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)

fun boundedSubtitleDelayMs(delayMs: Int): Int = delayMs.coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)

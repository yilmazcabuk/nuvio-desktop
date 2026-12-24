package com.nuvio.app.features.player

/** Replacement also clears missing values. Import-only settings survive a missing value. */
enum class PlayerSettingSync {
    REPLACE, LOCAL, IMPORT_ONLY, CLEAR_ONLY;

    val export: Boolean get() = this == REPLACE
    val restore: Boolean get() = this == REPLACE || this == IMPORT_ONLY
    val clearBeforeRestore: Boolean get() = this == REPLACE || this == CLEAR_ONLY
}

/** Differences in playback preferences between mobile and desktop clients. */
enum class PlayerPreferencePlatform {
    ANDROID, IOS, DESKTOP;

    // Desktop has historically reset buffer settings even though they are never uploaded.
    val bufferSync: PlayerSettingSync
        get() = if (this == DESKTOP) PlayerSettingSync.CLEAR_ONLY else PlayerSettingSync.LOCAL
    val externalAppSync: PlayerSettingSync
        get() = if (this == DESKTOP) PlayerSettingSync.LOCAL else PlayerSettingSync.REPLACE
    val externalSkipSegmentsSync: PlayerSettingSync
        get() = if (this == IOS) PlayerSettingSync.CLEAR_ONLY else PlayerSettingSync.REPLACE
    val introSubmitSync: PlayerSettingSync
        get() = if (this == IOS) PlayerSettingSync.LOCAL else PlayerSettingSync.IMPORT_ONLY
    val desktopSubtitleSync: PlayerSettingSync
        get() = if (this == DESKTOP) PlayerSettingSync.REPLACE else PlayerSettingSync.LOCAL
    val supportsLibassSettings: Boolean get() = this != IOS

    fun vodCacheSizeMb(sizeMb: Int): Int =
        if (this == ANDROID) sizeMb.coerceIn(VodCacheSizing.MIN_SIZE_MB, VodCacheSizing.MAX_SIZE_MB) else sizeMb

    /** Desktop ignores a forced flag without a track. Mobile retains it even if false. */
    fun selectedTracks(preference: PersistedPlayerTrackPreference): PersistedPlayerTrackPreference? {
        val empty = if (this == DESKTOP) {
            PersistedPlayerTrackPreference(
                subtitleIsForced = preference.subtitleIsForced,
                secondarySubtitleIsForced = preference.secondarySubtitleIsForced,
            )
        } else {
            PersistedPlayerTrackPreference()
        }
        return preference.takeUnless { it == empty }
    }

    fun audioDelayPreference(delayMs: Int): Int? =
        if (delayMs == 0 && this != DESKTOP) null else boundedAudioDelayMs(delayMs)
}

fun boundedAudioDelayMs(delayMs: Int): Int = delayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)

fun boundedSubtitleDelayMs(delayMs: Int): Int = delayMs.coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)

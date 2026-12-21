package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerPreferencePolicyTest {
    @Test
    fun importOnlyAndClearOnlyNeverExposeLocalValues() {
        assertFalse(PlayerSettingSync.IMPORT_ONLY.export)
        assertTrue(PlayerSettingSync.IMPORT_ONLY.restore)
        assertFalse(PlayerSettingSync.IMPORT_ONLY.clearBeforeRestore)
        assertFalse(PlayerSettingSync.CLEAR_ONLY.export)
        assertFalse(PlayerSettingSync.CLEAR_ONLY.restore)
        assertTrue(PlayerSettingSync.CLEAR_ONLY.clearBeforeRestore)
    }

    @Test
    fun playerCapabilitiesDetermineWhichSettingsAreShared() {
        with(PlayerPreferencePlatform.DESKTOP) {
            assertEquals(PlayerSettingSync.LOCAL, externalAppSync)
            assertEquals(PlayerSettingSync.REPLACE, desktopSubtitleSync)
            assertEquals(PlayerSettingSync.CLEAR_ONLY, bufferSync)
        }
        with(PlayerPreferencePlatform.IOS) {
            assertEquals(PlayerSettingSync.CLEAR_ONLY, externalSkipSegmentsSync)
            assertEquals(PlayerSettingSync.LOCAL, introSubmitSync)
            assertFalse(supportsLibassSettings)
        }
        with(PlayerPreferencePlatform.ANDROID) {
            assertEquals(PlayerSettingSync.LOCAL, bufferSync)
            assertEquals(PlayerSettingSync.REPLACE, externalAppSync)
            assertEquals(PlayerSettingSync.IMPORT_ONLY, introSubmitSync)
            assertEquals(VodCacheSizing.MAX_SIZE_MB, vodCacheSizeMb(Int.MAX_VALUE))
        }
    }

    @Test
    fun mobileAndDesktopHandleAbsentTracksAndZeroDelayDifferently() {
        val forcedOnly = PersistedPlayerTrackPreference(subtitleIsForced = false)
        val selected = forcedOnly.copy(audioLanguage = "en")
        for (platform in PlayerPreferencePlatform.entries) {
            val desktop = platform == PlayerPreferencePlatform.DESKTOP
            assertNull(platform.selectedTracks(PersistedPlayerTrackPreference()))
            assertEquals(if (desktop) null else forcedOnly, platform.selectedTracks(forcedOnly))
            assertEquals(selected, platform.selectedTracks(selected))
            assertEquals(if (desktop) 0 else null, platform.audioDelayPreference(0))
            assertEquals(AUDIO_DELAY_MIN_MS, platform.audioDelayPreference(Int.MIN_VALUE))
        }
        assertEquals(SUBTITLE_DELAY_MAX_MS, boundedSubtitleDelayMs(Int.MAX_VALUE))
    }
}

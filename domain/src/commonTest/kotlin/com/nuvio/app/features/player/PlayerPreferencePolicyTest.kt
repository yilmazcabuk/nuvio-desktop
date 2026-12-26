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
        with(PlayerPreferencePolicy) {
            assertEquals(PlayerSettingSync.LOCAL, externalAppSync)
            assertEquals(PlayerSettingSync.REPLACE, desktopSubtitleSync)
            assertEquals(PlayerSettingSync.CLEAR_ONLY, bufferSync)
            assertEquals(PlayerSettingSync.REPLACE, externalSkipSegmentsSync)
            assertEquals(PlayerSettingSync.IMPORT_ONLY, introSubmitSync)
        }
    }

    @Test
    fun ignoreForcedFlagsWithoutTracksAndKeepZeroDelay() {
        val forcedOnly = PersistedPlayerTrackPreference(subtitleIsForced = false)
        val selected = forcedOnly.copy(audioLanguage = "en")
        assertNull(PlayerPreferencePolicy.selectedTracks(PersistedPlayerTrackPreference()))
        assertNull(PlayerPreferencePolicy.selectedTracks(forcedOnly))
        assertEquals(selected, PlayerPreferencePolicy.selectedTracks(selected))
        assertEquals(0, boundedAudioDelayMs(0))
        assertEquals(AUDIO_DELAY_MIN_MS, boundedAudioDelayMs(Int.MIN_VALUE))
        assertEquals(SUBTITLE_DELAY_MAX_MS, boundedSubtitleDelayMs(Int.MAX_VALUE))
    }
}

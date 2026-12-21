package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class EngineSwitchTrackSelectionTest {
    @Test
    fun explicitOffSurvivesWithoutReadingControllerTracks() {
        val disabled = requireNotNull(captureEngineSwitchPreference(null, null, true, -1, emptyList()) {
            error("Controller tracks must not override an explicit choice")
        })
        assertEquals(SubtitleCarryOver.Disabled, subtitleCarryOver(disabled, emptyList(), emptyList(), false))
        assertNull(captureEngineSwitchPreference(null, null, false, -1, emptyList()) { emptyList() })
    }

    @Test
    fun waitsForAvailableTracksAndIgnoresEngineSpecificIds() {
        val preference = PersistedPlayerTrackPreference(audioName = "Original", audioTrackId = "1")
        val wrong = AudioTrack(0, "1", "Commentary")
        val right = AudioTrack(1, "2", "Original")
        assertEquals(AudioCarryOver.Pending, audioCarryOver(preference, emptyList()))
        assertEquals(AudioCarryOver.Skipped, audioCarryOver(preference, listOf(wrong)))
        assertEquals(right, assertIs<AudioCarryOver.Selected>(audioCarryOver(preference, listOf(wrong, right))).track)
    }

    @Test
    fun loadingAddonsDelayRestoreUntilSubtitleArrives() {
        val addon = AddonSubtitle("one", "url", "en", "English")
        val captured = requireNotNull(captureEngineSwitchPreference(null, addon, true, -1, emptyList()) { emptyList() })
        assertNull(captured.addonSubtitleItemId)
        assertEquals(SubtitleCarryOver.Pending, subtitleCarryOver(captured, emptyList(), emptyList(), true))
        assertEquals(SubtitleCarryOver.Skipped, subtitleCarryOver(captured, emptyList(), emptyList(), false))
        assertEquals(SubtitleCarryOver.External(addon), subtitleCarryOver(captured, emptyList(), listOf(addon), true))
    }
}

package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PlaybackTracksTest {
    @Test
    fun switchingSubtitleSourcesKeepsAudioAndDropsIncompatibleIdentifiers() {
        val episode = subtitlePreferenceItemKey("v", 1, 2)
        val addon = PersistedPlayerTrackPreference()
            .withAudio(AudioTrack(0, "de", "German"))
            .withAddonSubtitle(AddonSubtitle("id", "url", "en", "English"), episode)
        assertEquals("url", persistedAddonSubtitleUrlForItem(addon, "v|1|2"))
        assertNull(persistedAddonSubtitleUrlForItem(addon, "v|1|3"))
        val internal = addon.withInternalSubtitle(SubtitleTrack(3, "forced", "Forced", isForced = true))
        assertNull(internal.addonSubtitleUrl)
        assertNull(internal.addonSubtitleItemId)
        assertEquals(true, internal.subtitleIsForced)
        val disabled = internal.withInternalSubtitle(null)
        assertEquals(PersistedSubtitleSelectionType.DISABLED, disabled.subtitleType)
        assertNull(disabled.subtitleTrackId)
        assertEquals("de", disabled.audioTrackId)
    }

    @Test
    fun cueDelayCompensatesReactionTimeAndClampsBeforeConvertingToInt() {
        assertEquals(700, subtitleDelayForCue(3_000, 2_000))
        assertEquals(SUBTITLE_DELAY_MIN_MS, subtitleDelayForCue(0, 3_000_000_000))
    }

    @Test
    fun fontImportRejectsTruncatedTablesAndUnsupportedContainers() {
        val truncated = byteArrayOf(0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0)
        assertFalse(isSupportedSubtitleFont("font.ttf", truncated))
        assertFalse(isSupportedSubtitleFont("font.otf", "this is not a font".encodeToByteArray()))
        assertFalse(isSupportedSubtitleFont("font.woff", truncated))
        val overflowing = truncated + ByteArray(16) { -1 }
        assertFalse(isSupportedSubtitleFont("font.ttf", overflowing))
    }
}

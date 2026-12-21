package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReferenceTrackRulesTest {
    private val cues = List(10) { SubtitleSyncCue(it * 6_000L, it * 6_000L + 1_000, "Dialogue") }
    private val track = ReferenceTrack("en", "en", cues)

    @Test
    fun identicalTimingsPreferTheNonSdhReference() {
        val sdh = track.copy(key = "cc", roleFlags = AutoSyncTrackFlags.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND)
        assertTrue(isSdhReferenceTrack(sdh))
        assertFalse(isSdhReferenceTrack(track))
        assertEquals(listOf(track), deduplicateReferenceTracks(listOf(sdh, track)))
    }

    @Test
    fun shiftedCuesMustPreserveBothBoundaries() {
        val shifted = cues.map { it.copy(startTimeMs = it.startTimeMs + 400, endTimeMs = it.endTimeMs + 400) }
        assertEquals(400L, constantTimelineShiftMs(cues, shifted))
        assertNull(constantTimelineShiftMs(cues, shifted.dropLast(1) + cues.last()))
    }

    @Test
    fun forcedTracksStayOutOfTheMainDialoguePool() {
        val forced = track.copy(selectionFlags = AutoSyncTrackFlags.SELECTION_FLAG_FORCED)
        assertTrue(buildReferenceProfile(track).fullDialogue)
        assertFalse(buildReferenceProfile(forced).fullDialogue)
    }
}

package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncSelectedSubtitleTest {
    @Test
    fun restoredSelectionRetriesOtherSubtitlesOnlyWithUsableReference() = runTest {
        val calls = mutableListOf<AutoSyncCandidateScope>()
        val result = syncSelectedSubtitle(
            url = "original",
            scope = AutoSyncCandidateScope.SELECTED_THEN_SEARCH,
            search = { scope, report ->
                calls += scope
                if (scope == AutoSyncCandidateScope.STARTUP_SEARCH) {
                    match("alternative")
                } else {
                    report(AutoSyncAnalysisOutcome.NO_FIT)
                    null
                }
            },
            isCurrent = { true },
            toleranceMs = { 500 },
            writeRetimed = { "replacement" },
            takeOverWithAudio = { error("matched") },
        )
        assertEquals(listOf(AutoSyncCandidateScope.SELECTED_THEN_SEARCH, AutoSyncCandidateScope.STARTUP_SEARCH), calls)
        assertEquals(SubtitleSyncResult.Applied("alternative", "replacement"), result)
    }

    @Test
    fun missingReferenceOffersAudioWhileUnavailableSubtitleCannot() = runTest {
        suspend fun missing(outcome: AutoSyncAnalysisOutcome) = syncSelectedSubtitle(
            url = "original",
            scope = AutoSyncCandidateScope.SELECTED_ONLY,
            search = { _, report ->
                report(outcome)
                null
            },
            isCurrent = { true },
            toleranceMs = { 500 },
            writeRetimed = { error("no match") },
            takeOverWithAudio = { true },
        )
        assertEquals(SubtitleSyncResult.AudioFallback, missing(AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE))
        assertEquals(SubtitleSyncResult.Failed(AutoSyncState.FAILED), missing(AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE))
    }

    @Test
    fun smallCorrectionsSkipWritingAndSupersededWritesNeverApply() = runTest {
        var current = true
        suspend fun run(tolerance: Int) = syncSelectedSubtitle(
            url = "original",
            scope = AutoSyncCandidateScope.SELECTED_ONLY,
            search = { _, _ -> match("original") },
            isCurrent = { current },
            toleranceMs = { tolerance },
            writeRetimed = {
                current = false
                "late"
            },
            takeOverWithAudio = { false },
        )
        assertEquals(SubtitleSyncResult.Applied("original", null), run(500))
        assertEquals(SubtitleSyncResult.Superseded, run(0))
    }

    private fun match(url: String) = AutoSyncResolvedTimeline(
        subtitleUrl = url,
        subtitleHeaders = emptyMap(),
        subtitleBody = null,
        timeline = AutoSyncTimelineRetimer.buildDelayOnlyTimeline(
            target = listOf(SubtitleSyncCue(1_000L, 2_000L, "Hello")),
            alignment = AutoSyncDelayOnlyAlignment(100.0, 1.0, 1.0, 1),
        ),
    )
}

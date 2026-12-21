package com.nuvio.app.features.audiosync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SpotSyncRulesTest {
    private fun reference(url: String, language: String) = AudioSyncReference(url, language, emptyMap())
    private fun model(shift: Double) = SubtitleSyncModel(listOf(SubtitleSyncSegment(0L, 1.0, shift)))

    @Test
    fun localEnglishReferencesWinOverDuplicatesFromFallback() {
        val local = reference("a", "en-US")
        val french = reference("b", "fra")
        val other = reference("c", "eng")
        val fallback = SpotSyncRules.englishFallback(listOf(french, reference("a", "en"), other))
        assertEquals(listOf(local, other), SpotSyncRules.englishCandidates(listOf(french, local), fallback))
        assertFalse(SpotSyncRules.audioIsForeign("und"))
        assertTrue(SpotSyncRules.audioIsForeign("fr"))
    }

    @Test
    fun alternativesStayInTheCurrentLanguage() {
        val current = reference("a", "fr")
        val other = reference("b", "fr")
        val candidates = listOf(current, other, other, reference("c", "eng"))
        assertEquals(listOf(other), SpotSyncRules.alternatives(candidates, "a") { _, _ -> null })
        assertTrue(SpotSyncRules.alternatives(candidates, "missing") { _, _ -> null }.isEmpty())
    }

    @Test
    fun dialogueNeedsEnoughWordsToClassify() {
        fun dialogue(n: Int) = listOf(Triple(0L, 1000L, "the ".repeat(n)))
        assertFalse(SpotSyncRules.looksEnglish(dialogue(49)))
        assertTrue(SpotSyncRules.looksEnglish(dialogue(50)))
        assertTrue(SpotSyncRules.isPlaylistUrl("https://host/a.M3U8?token=2"))
        assertFalse(SpotSyncRules.isPlaylistUrl("https://host/movie?redirect=a.mpd"))
    }

    @Test
    fun meteredSamplingAndRestartsRespectTheRemainingBudget() {
        assertEquals(AudioSampleBudget(4, 130_000_000, 380_000_000),
            SpotSyncRules.budget(AudioSamplingMode.HIGH, true, 20_000_000))
        assertEquals(AudioSampleBudget(3, 10_000_000, 10_000_000),
            SpotSyncRules.budget(AudioSamplingMode.HIGH, false, 65_000_000))
        assertNull(SpotSyncRules.budget(AudioSamplingMode.LOW, true, 65_000_001))
    }

    @Test
    fun handoverRequiresMatchingSubtitleAndFinalAdjustmentNeedsOneSecond() {
        val previous = model(0.0)
        val pending = SyncHandover("a", previous, "asr")
        assertSame(pending, pending.forSubtitle("a"))
        assertNull(pending.forSubtitle("b"))
        fun status(shift: Double, wasFinal: Boolean) =
            SpotSyncRules.recognitionStatus(previous, model(shift), 10_000L, true, wasFinal, 1.0)
        assertIs<AudioSyncStatus.Synced>(status(0.0, false))
        assertNull(status(999.0, true))
        assertIs<AudioSyncStatus.Adjusted>(status(1000.0, true))
    }
}

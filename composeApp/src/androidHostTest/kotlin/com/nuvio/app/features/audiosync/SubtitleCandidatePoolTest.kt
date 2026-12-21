package com.nuvio.app.features.audiosync

import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubtitleCandidatePoolTest {
    private val durationMs = 20 * 60_000L

    @Test
    fun scoringTwelveFilesStaysCheap() {
        val spoken = cues(Random(900), durationMs)
        val speech = speechFor(spoken, shiftMs = 0.0, random = Random(901))
        fun pool() = SubtitleCandidatePool(PlatformAudioSyncLock(), SubtitleSpeechTrack.fromCues(cues(Random(902), durationMs))).apply {
            repeat(12) { addCandidate("decoy$it", cues(Random(910 + it), durationMs)) }
        }
        pool().update(speech, null, nowMs = 0L) // JIT warm-up
        val measured = pool()
        val started = System.nanoTime()
        measured.update(speech, null, nowMs = 0L)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("scoring 12 candidates on 20 min of audio took ${elapsedMs}ms (${measured.summary})")
        assertTrue(elapsedMs < 5_000, "took ${elapsedMs}ms")
    }

    @Test
    fun regionalVariantsThatAreSeparateTranslationsGetTheirOwnKey() {
        val expected = mapOf(
            "por-BR" to listOf(
                "pt-BR", "pt_br", "PT-BR", "pob", "pb", "por-BR",
                "Portuguese (Brazil)", "Portuguese (Brazilian)", "Portuguese - Brazil", "Portuguese (BR)",
            ),
            "por" to listOf("pt", "pt-PT", "pt_PT", "por", "Portuguese", "Portuguese (Portugal)", "Portuguese (European)"),
            "spa-419" to listOf(
                "es-419", "es_419", "es-MX", "es-LA", "spl", "ea",
                "Spanish (Latin America)", "Spanish (LA)", "Spanish (Latino)",
            ),
            "spa" to listOf("es", "es-ES", "spa", "spn", "sp", "Spanish", "Spanish (Spain)", "Spanish (EU)"),
            "zho-Hant" to listOf(
                "zh-Hant", "zh-TW", "zh-HK", "zh-Hant-TW", "zht", "chi-tw",
                "Chinese (Traditional)", "Chinese (Taiwan)", "Chinese (Hong Kong)",
            ),
            "zho" to listOf(
                "zh", "zh-Hans", "zh-CN", "zh-Hans-HK", "chi", "zho", "zhs", "chi-cn",
                "Chinese", "Chinese (Simplified)",
            ),
        )
        for ((key, labels) in expected) {
            for (label in labels) assertEquals(key, SubtitleCandidatePool.languageKey(label), "\"$label\"")
        }
    }

    @Test
    fun otherRegionsStillShareTheLanguage() {
        val expected = mapOf(
            "eng" to listOf("en", "en-US", "en-GB", "eng", "English", "English (SDH)"),
            "fra" to listOf("fr", "fr-CA", "fre", "fra", "French"),
            "ron" to listOf("ro", "rum", "Romanian"),
            "deu" to listOf("de", "de-AT", "ger", "German"),
        )
        for ((key, labels) in expected) {
            for (label in labels) assertEquals(key, SubtitleCandidatePool.languageKey(label), "\"$label\"")
        }
        assertNull(SubtitleCandidatePool.languageKey(null))
        assertNull(SubtitleCandidatePool.languageKey("  "))
    }

    private fun cues(random: Random, durationMs: Long): List<Triple<Long, Long, String>> {
        val cues = mutableListOf<Triple<Long, Long, String>>()
        var t = 5_000L + random.nextLong(20_000L)
        while (t < durationMs - 60_000L) {
            val length = 800L + random.nextLong(3_700L)
            cues += Triple(t, t + length, "line ${cues.size}")
            t += length + 200L + random.nextLong(if (random.nextInt(5) == 0) 9_000L else 2_500L)
        }
        return cues
    }

    /** Noisy detector output for speech where [cues] land when shifted by [shiftMs]. */
    private fun speechFor(cues: List<Triple<Long, Long, String>>, shiftMs: Double, random: Random): SpeechTimeline {
        val frameMs = SpeechTimeline.FRAME_DURATION_MS
        val frames = ((cues.maxOf { it.second } + shiftMs + 30_000) / frameMs).toInt()
        val speaking = BooleanArray(frames)
        val latencyMs = SubtitleAudioAligner.DETECTOR_BIAS_MS
        for ((start, stop, _) in cues) {
            val from = ((start + shiftMs + latencyMs) / frameMs).roundToInt().coerceIn(0, frames)
            val to = ((stop + shiftMs + latencyMs) / frameMs).roundToInt().coerceIn(0, frames)
            for (f in from until to) speaking[f] = true
        }
        val timeline = SpeechTimeline(PlatformAudioSyncLock())
        for (f in 0 until frames) {
            val p = if (speaking[f]) {
                if (random.nextFloat() < 0.25f) random.nextFloat() * 0.3f else 0.7f + random.nextFloat() * 0.3f
            } else {
                if (random.nextFloat() < 0.08f) 0.4f + random.nextFloat() * 0.5f else random.nextFloat() * 0.1f
            }
            timeline.record(f, p)
        }
        return timeline
    }
}

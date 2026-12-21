package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class EditPlaybackPreferencesTest {
    private val tracks = mutableMapOf<String, PersistedPlayerTrackPreference>()
    private val audio = mutableMapOf<String, Int>()
    private val subtitles = mutableMapOf<String, Int>()
    private var brightness: Float? = null
    private val preferences = EditPlaybackPreferences(object : PlaybackPreferenceStore {
        override fun load(contentId: String) = tracks[contentId]
        override fun save(contentId: String, preference: PersistedPlayerTrackPreference) { tracks[contentId] = preference }
        override fun loadAudioDelayMs(audioOutputKey: String) = audio[audioOutputKey]
        override fun saveAudioDelayMs(audioOutputKey: String, delayMs: Int) { audio[audioOutputKey] = delayMs }
        override fun loadSubtitleDelayMs(videoId: String) = subtitles[videoId]
        override fun saveSubtitleDelayMs(videoId: String, delayMs: Int) { subtitles[videoId] = delayMs }
        override fun loadBrightness() = brightness
        override fun saveBrightness(level: Float) { brightness = level }
    })

    @Test
    fun selectionsMergeWithinAContentIdAndIgnoreBlankIds() {
        preferences.selectInternalSubtitle(" ", null)
        preferences.selectAudio("movie", AudioTrack(0, "track", "Audio"))
        preferences.selectInternalSubtitle("movie", null)
        assertEquals(setOf("movie"), tracks.keys)
        assertEquals("track", preferences.tracks("movie")?.audioTrackId)
        assertEquals(PersistedSubtitleSelectionType.DISABLED, preferences.tracks("movie")?.subtitleType)
    }

    @Test
    fun delaysUseDifferentScopesAndTransientAudioDoesNotPersist() {
        assertEquals(50, preferences.setAudioDelay(null, 50))
        assertEquals(emptyMap(), audio)
        preferences.setAudioDelay("headset", Int.MAX_VALUE)
        preferences.setSubtitleDelay("episode", Int.MIN_VALUE)
        assertEquals(AUDIO_DELAY_MAX_MS, preferences.audioDelay("headset"))
        assertEquals(0, preferences.audioDelay("speaker"))
        assertEquals(SUBTITLE_DELAY_MIN_MS, preferences.subtitleDelay("episode"))
        assertEquals(0, preferences.subtitleDelay("other"))
    }

    @Test
    fun brightnessPersistsOnlyTheAppliedValue() {
        assertNull(preferences.setBrightness(Float.NaN) { error("unexpected") })
        preferences.setBrightness(2f) {
            assertEquals(1f, it)
            0.9f
        }
        preferences.setBrightness(0.1f) { null }
        assertEquals(0.9f, preferences.brightness())
    }
}

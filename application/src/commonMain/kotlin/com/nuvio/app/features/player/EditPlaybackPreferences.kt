package com.nuvio.app.features.player

interface PlaybackPreferenceStore {
    fun load(contentId: String): PersistedPlayerTrackPreference?
    fun save(contentId: String, preference: PersistedPlayerTrackPreference)
    fun loadSubtitleDelayMs(videoId: String): Int?
    fun saveSubtitleDelayMs(videoId: String, delayMs: Int)
    fun loadAudioDelayMs(audioOutputKey: String): Int?
    fun saveAudioDelayMs(audioOutputKey: String, delayMs: Int)
    fun loadBrightness(): Float?
    fun saveBrightness(level: Float)
}

class EditPlaybackPreferences(private val store: PlaybackPreferenceStore) {
    fun tracks(contentId: String): PersistedPlayerTrackPreference? =
        if (contentId.isBlank()) null else store.load(contentId)

    private fun update(contentId: String, change: (PersistedPlayerTrackPreference) -> PersistedPlayerTrackPreference) {
        if (contentId.isBlank()) return
        val current = store.load(contentId) ?: PersistedPlayerTrackPreference()
        store.save(contentId, change(current))
    }

    fun selectAudio(contentId: String, track: AudioTrack?) =
        update(contentId) { it.withAudio(track) }

    fun selectInternalSubtitle(contentId: String, track: SubtitleTrack?) =
        update(contentId) { it.withInternalSubtitle(track) }

    fun selectAddonSubtitle(contentId: String, subtitle: AddonSubtitle, itemId: String) =
        update(contentId) { it.withAddonSubtitle(subtitle, itemId) }

    fun subtitleDelay(videoId: String): Int = store.loadSubtitleDelayMs(videoId) ?: 0

    fun setSubtitleDelay(videoId: String, delayMs: Int): Int =
        delayMs.coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS).also {
            store.saveSubtitleDelayMs(videoId, it)
        }

    fun audioDelay(outputKey: String): Int = store.loadAudioDelayMs(outputKey) ?: 0

    fun setAudioDelay(outputKey: String?, delayMs: Int): Int =
        delayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS).also {
            if (outputKey != null) store.saveAudioDelayMs(outputKey, it)
        }

    fun brightness(): Float? = store.loadBrightness()?.takeIf { it in 0f..1f }

    fun setBrightness(level: Float, apply: (Float) -> Float?): Float? {
        if (!level.isFinite()) return null
        return apply(level.coerceIn(0f, 1f))?.also(store::saveBrightness)
    }
}

package com.nuvio.app.features.player

internal val playbackPreferences = EditPlaybackPreferences(object : PlaybackPreferenceStore {
    override fun load(contentId: String) = PlayerTrackPreferenceStorage.load(contentId)
    override fun save(contentId: String, preference: PersistedPlayerTrackPreference) =
        PlayerTrackPreferenceStorage.save(contentId, preference)

    override fun loadSubtitleDelayMs(videoId: String) = PlayerTrackPreferenceStorage.loadSubtitleDelayMs(videoId)
    override fun saveSubtitleDelayMs(videoId: String, delayMs: Int) =
        PlayerTrackPreferenceStorage.saveSubtitleDelayMs(videoId, delayMs)

    override fun loadAudioDelayMs(audioOutputKey: String) = PlayerTrackPreferenceStorage.loadAudioDelayMs(audioOutputKey)
    override fun saveAudioDelayMs(audioOutputKey: String, delayMs: Int) =
        PlayerTrackPreferenceStorage.saveAudioDelayMs(audioOutputKey, delayMs)

    override fun loadBrightness() = PlayerSettingsStorage.loadPlaybackBrightness()
    override fun saveBrightness(level: Float) = PlayerSettingsStorage.savePlaybackBrightness(level)
})

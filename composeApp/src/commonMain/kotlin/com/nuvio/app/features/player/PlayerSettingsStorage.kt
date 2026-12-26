package com.nuvio.app.features.player

import com.nuvio.app.core.storage.PlatformPreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.decodeSyncBoolean
import com.nuvio.app.core.sync.decodeSyncFloat
import com.nuvio.app.core.sync.decodeSyncInt
import com.nuvio.app.core.sync.decodeSyncString
import com.nuvio.app.core.sync.decodeSyncStringSet
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncFloat
import com.nuvio.app.core.sync.encodeSyncInt
import com.nuvio.app.core.sync.encodeSyncString
import com.nuvio.app.core.sync.encodeSyncStringSet
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

internal object PlayerSettingsStorage : PlayerSettingsPreferences()

private class SettingType<T : Any>(
    val read: PlatformPreferences.(String) -> T?,
    val write: PlatformPreferences.(String, T) -> Unit,
    val encode: (T) -> JsonObject,
    val decode: JsonObject.(String) -> T?,
)

private val boolean = SettingType<Boolean>(
    PlatformPreferences::getBoolean, PlatformPreferences::putBoolean,
    ::encodeSyncBoolean, JsonObject::decodeSyncBoolean,
)
private val integer = SettingType<Int>(
    PlatformPreferences::getInt, PlatformPreferences::putInt,
    ::encodeSyncInt, JsonObject::decodeSyncInt,
)
private val decimal = SettingType<Float>(
    PlatformPreferences::getFloat, PlatformPreferences::putFloat,
    ::encodeSyncFloat, JsonObject::decodeSyncFloat,
)
private val text = SettingType<String>(
    PlatformPreferences::getString, PlatformPreferences::putString,
    ::encodeSyncString, JsonObject::decodeSyncString,
)
private val stringSet = SettingType<Set<String>>(
    PlatformPreferences::getStringSet, PlatformPreferences::putStringSet,
    ::encodeSyncStringSet, JsonObject::decodeSyncStringSet,
)
private val optionalText = SettingType<String>(
    PlatformPreferences::getString,
    { key, value -> putString(key, value.takeIf(String::isNotBlank)) },
    ::encodeSyncString, JsonObject::decodeSyncString,
)

/** The same field definition drives profile storage and the typed sync payload. */
internal open class PlayerSettingsPreferences(
    protected val store: PlatformPreferences = PlatformPreferences("nuvio_player_settings"),
) {
    private val syncFields = mutableListOf<Setting<*>>()

    private inner class Setting<T : Any>(
        val key: String,
        val type: SettingType<T>,
        val sync: PlayerSettingSync = PlayerSettingSync.REPLACE,
    ) {
        init {
            if (sync != PlayerSettingSync.LOCAL) syncFields.add(this)
        }

        val scopedKey: String get() = ProfileScopedKey.of(key)

        fun load(): T? = type.read(store, scopedKey)

        fun save(value: T?) {
            if (value == null) store.remove(scopedKey) else type.write(store, scopedKey, value)
        }

        fun encode(): JsonObject? = load()?.let(type.encode)

        fun restore(payload: JsonObject) {
            type.decode(payload, key)?.let(::save)
        }
    }

    fun exportToSyncPayload(): JsonObject = buildJsonObject {
        for (field in syncFields) {
            if (field.sync.export) field.encode()?.let { put(field.key, it) }
        }
    }

    fun replaceFromSyncPayload(payload: JsonObject) {
        store.removeAll(syncFields.filter { it.sync.clearBeforeRestore }.map { it.scopedKey })
        for (field in syncFields) {
            if (field.sync.restore) field.restore(payload)
        }
    }

    private val playbackBrightness = Setting("playback_brightness", decimal, PlayerSettingSync.LOCAL)
    fun loadPlaybackBrightness(): Float? = playbackBrightness.load()
    fun savePlaybackBrightness(level: Float) = playbackBrightness.save(level)

    private val useLegacyPlayerLayout = Setting("use_legacy_player_layout", boolean, PlayerSettingSync.LOCAL)
    fun loadUseLegacyPlayerLayout(): Boolean? = useLegacyPlayerLayout.load()
    fun saveUseLegacyPlayerLayout(enabled: Boolean) = useLegacyPlayerLayout.save(enabled)

    private val showLoadingOverlay = Setting("show_loading_overlay", boolean)
    fun loadShowLoadingOverlay(): Boolean? = showLoadingOverlay.load()
    fun saveShowLoadingOverlay(enabled: Boolean) = showLoadingOverlay.save(enabled)

    private val showPlayerLoadingStatus = Setting("show_player_loading_status", boolean)
    fun loadShowPlayerLoadingStatus(): Boolean? = showPlayerLoadingStatus.load()
    fun saveShowPlayerLoadingStatus(enabled: Boolean) = showPlayerLoadingStatus.save(enabled)

    private val pauseOverlayEnabled = Setting("pause_overlay_enabled", boolean)
    fun loadPauseOverlayEnabled(): Boolean? = pauseOverlayEnabled.load()
    fun savePauseOverlayEnabled(enabled: Boolean) = pauseOverlayEnabled.save(enabled)

    private val showParentalGuide = Setting("show_parental_guide", boolean)
    fun loadShowParentalGuide(): Boolean? = showParentalGuide.load()
    fun saveShowParentalGuide(enabled: Boolean) = showParentalGuide.save(enabled)

    private val resizeMode = Setting("resize_mode", text)
    fun loadResizeMode(): String? = resizeMode.load()
    fun saveResizeMode(mode: String) = resizeMode.save(mode)

    private val holdToSpeedEnabled = Setting("hold_to_speed_enabled", boolean)
    fun loadHoldToSpeedEnabled(): Boolean? = holdToSpeedEnabled.load()
    fun saveHoldToSpeedEnabled(enabled: Boolean) = holdToSpeedEnabled.save(enabled)

    private val holdToSpeedValue = Setting("hold_to_speed_value", decimal)
    fun loadHoldToSpeedValue(): Float? = holdToSpeedValue.load()
    fun saveHoldToSpeedValue(speed: Float) = holdToSpeedValue.save(speed)

    private val touchGesturesEnabled = Setting("touch_gestures_enabled", boolean)
    fun loadTouchGesturesEnabled(): Boolean? = touchGesturesEnabled.load()
    fun saveTouchGesturesEnabled(enabled: Boolean) = touchGesturesEnabled.save(enabled)

    private val externalPlayerEnabled =
        Setting("desktop_external_player_enabled", boolean, PlayerPreferencePolicy.externalAppSync)
    fun loadExternalPlayerEnabled(): Boolean? = externalPlayerEnabled.load()
    fun saveExternalPlayerEnabled(enabled: Boolean) = externalPlayerEnabled.save(enabled)

    private val externalPlayerForwardSubtitles = Setting("external_player_forward_subtitles", boolean)
    fun loadExternalPlayerForwardSubtitles(): Boolean? = externalPlayerForwardSubtitles.load()
    fun saveExternalPlayerForwardSubtitles(enabled: Boolean) = externalPlayerForwardSubtitles.save(enabled)

    private val externalPlayerSendSkipSegments =
        Setting("external_player_send_skip_segments", boolean, PlayerPreferencePolicy.externalSkipSegmentsSync)
    fun loadExternalPlayerSendSkipSegments(): Boolean? = externalPlayerSendSkipSegments.load()
    fun saveExternalPlayerSendSkipSegments(enabled: Boolean) = externalPlayerSendSkipSegments.save(enabled)

    private val externalPlayerId =
        Setting("desktop_external_player_id", optionalText, PlayerPreferencePolicy.externalAppSync)
    fun loadExternalPlayerId(): String? = externalPlayerId.load()
    fun saveExternalPlayerId(playerId: String?) = externalPlayerId.save(playerId)

    private val customPlayerPath = Setting("desktop_custom_player_path", optionalText, PlayerSettingSync.LOCAL)
    fun loadCustomPlayerPath(): String? = customPlayerPath.load()
    fun saveCustomPlayerPath(path: String?) = customPlayerPath.save(path)

    private val preferredAudioLanguage = Setting("preferred_audio_language", text)
    fun loadPreferredAudioLanguage(): String? = preferredAudioLanguage.load()
    fun savePreferredAudioLanguage(language: String) = preferredAudioLanguage.save(language)

    private val secondaryPreferredAudioLanguage = Setting("secondary_preferred_audio_language", optionalText)
    fun loadSecondaryPreferredAudioLanguage(): String? = secondaryPreferredAudioLanguage.load()
    fun saveSecondaryPreferredAudioLanguage(language: String?) = secondaryPreferredAudioLanguage.save(language)

    private val preferredSubtitleLanguage = Setting("preferred_subtitle_language", text)
    fun loadPreferredSubtitleLanguage(): String? = preferredSubtitleLanguage.load()
    fun savePreferredSubtitleLanguage(language: String) = preferredSubtitleLanguage.save(language)

    private val secondaryPreferredSubtitleLanguage = Setting("secondary_preferred_subtitle_language", optionalText)
    fun loadSecondaryPreferredSubtitleLanguage(): String? = secondaryPreferredSubtitleLanguage.load()
    fun saveSecondaryPreferredSubtitleLanguage(language: String?) =
        secondaryPreferredSubtitleLanguage.save(language)

    private val subtitleTextColor = Setting("subtitle_text_color", text)
    fun loadSubtitleTextColor(): String? = subtitleTextColor.load()
    fun saveSubtitleTextColor(colorHex: String) = subtitleTextColor.save(colorHex)

    private val subtitleAppearance = Setting("subtitle_appearance", text)
    fun loadSubtitleAppearance(): String? = subtitleAppearance.load()
    fun saveSubtitleAppearance(value: String) = subtitleAppearance.save(value)

    private val assSubtitleStyle = Setting("subtitle_ass_style", text)
    fun loadAssSubtitleStyle(): String? = assSubtitleStyle.load()
    fun saveAssSubtitleStyle(value: String) = assSubtitleStyle.save(value)

    private val subtitleBackgroundColor = Setting("subtitle_background_color", text)
    fun loadSubtitleBackgroundColor(): String? = subtitleBackgroundColor.load()
    fun saveSubtitleBackgroundColor(colorHex: String) = subtitleBackgroundColor.save(colorHex)

    private val subtitleOutlineColor = Setting("subtitle_outline_color", text)
    fun loadSubtitleOutlineColor(): String? = subtitleOutlineColor.load()
    fun saveSubtitleOutlineColor(colorHex: String) = subtitleOutlineColor.save(colorHex)

    private val subtitleOutlineEnabled = Setting("subtitle_outline_enabled", boolean)
    fun loadSubtitleOutlineEnabled(): Boolean? = subtitleOutlineEnabled.load()
    fun saveSubtitleOutlineEnabled(enabled: Boolean) = subtitleOutlineEnabled.save(enabled)

    private val subtitleOutlineWidth = Setting("subtitle_outline_width", integer)
    fun loadSubtitleOutlineWidth(): Int? = subtitleOutlineWidth.load()
    fun saveSubtitleOutlineWidth(width: Int) = subtitleOutlineWidth.save(width)

    private val subtitleBold = Setting("subtitle_bold", boolean)
    fun loadSubtitleBold(): Boolean? = subtitleBold.load()
    fun saveSubtitleBold(enabled: Boolean) = subtitleBold.save(enabled)

    private val subtitleFontSizeSp = Setting("subtitle_font_size_sp", integer)
    fun loadSubtitleFontSizeSp(): Int? = subtitleFontSizeSp.load()
    fun saveSubtitleFontSizeSp(fontSizeSp: Int) = subtitleFontSizeSp.save(fontSizeSp)

    private val subtitleBottomOffset = Setting("subtitle_bottom_offset", integer)
    fun loadSubtitleBottomOffset(): Int? = subtitleBottomOffset.load()
    fun saveSubtitleBottomOffset(bottomOffset: Int) = subtitleBottomOffset.save(bottomOffset)

    private val subtitleStripSdh = Setting("subtitle_strip_sdh", boolean)
    fun loadSubtitleStripSdh(): Boolean? = subtitleStripSdh.load()
    fun saveSubtitleStripSdh(enabled: Boolean) = subtitleStripSdh.save(enabled)

    private val subtitleUseForcedSubtitles = Setting("subtitle_use_forced_subtitles", boolean)
    fun loadSubtitleUseForcedSubtitles(): Boolean? = subtitleUseForcedSubtitles.load()
    fun saveSubtitleUseForcedSubtitles(enabled: Boolean) = subtitleUseForcedSubtitles.save(enabled)

    private val subtitleShowOnlyPreferredLanguages = Setting("subtitle_show_only_preferred_languages", boolean)
    fun loadSubtitleShowOnlyPreferredLanguages(): Boolean? = subtitleShowOnlyPreferredLanguages.load()
    fun saveSubtitleShowOnlyPreferredLanguages(enabled: Boolean) = subtitleShowOnlyPreferredLanguages.save(enabled)

    private val addonSubtitleStartupMode =
        Setting("addon_subtitle_startup_mode", text, PlayerPreferencePolicy.desktopSubtitleSync)
    fun loadAddonSubtitleStartupMode(): String? = addonSubtitleStartupMode.load()
    fun saveAddonSubtitleStartupMode(mode: String) = addonSubtitleStartupMode.save(mode)

    private val streamReuseLastLinkEnabled = Setting("stream_reuse_last_link_enabled", boolean)
    fun loadStreamReuseLastLinkEnabled(): Boolean? = streamReuseLastLinkEnabled.load()
    fun saveStreamReuseLastLinkEnabled(enabled: Boolean) = streamReuseLastLinkEnabled.save(enabled)

    private val streamReuseLastLinkCacheHours = Setting("stream_reuse_last_link_cache_hours", integer)
    fun loadStreamReuseLastLinkCacheHours(): Int? = streamReuseLastLinkCacheHours.load()
    fun saveStreamReuseLastLinkCacheHours(hours: Int) = streamReuseLastLinkCacheHours.save(hours)

    private val streamAutoPlayFallbackOnFailure = Setting("stream_auto_play_fallback_on_failure", boolean)
    fun loadStreamAutoPlayFallbackOnFailure(): Boolean? = streamAutoPlayFallbackOnFailure.load()
    fun saveStreamAutoPlayFallbackOnFailure(enabled: Boolean) = streamAutoPlayFallbackOnFailure.save(enabled)

    private val streamAutoPlayFallbackMaxSources = Setting("stream_auto_play_fallback_max_sources", integer)
    fun loadStreamAutoPlayFallbackMaxSources(): Int? = streamAutoPlayFallbackMaxSources.load()
    fun saveStreamAutoPlayFallbackMaxSources(count: Int) = streamAutoPlayFallbackMaxSources.save(count)

    private val streamAutoPlayFallbackStartupTimeoutSeconds =
        Setting("stream_auto_play_fallback_startup_timeout_seconds", integer)
    fun loadStreamAutoPlayFallbackStartupTimeoutSeconds(): Int? =
        streamAutoPlayFallbackStartupTimeoutSeconds.load()
    fun saveStreamAutoPlayFallbackStartupTimeoutSeconds(seconds: Int) =
        streamAutoPlayFallbackStartupTimeoutSeconds.save(seconds)

    // Preserve other clients' settings when a Windows profile is synced back to the server.
    init {
        Setting("android_playback_engine", text)
        Setting("auto_switch_playback_engine_on_error", boolean)
        Setting("android_libmpv_video_output", text)
        Setting("android_libmpv_hardware_decoding_enabled", boolean)
        Setting("android_libmpv_yuv420p_enabled", boolean)
        Setting("ios_video_output_preset", text)
        Setting("ios_tone_mapping_mode", text)
        Setting("ios_target_primaries", text)
        Setting("ios_target_transfer", text)
        Setting("ios_hardware_decoder_mode", text)
        Setting("ios_audio_output_mode", text)
        Setting("ios_extended_dynamic_range_enabled", boolean)
        Setting("ios_target_colorspace_hint_enabled", boolean)
        Setting("ios_hdr_compute_peak_enabled", boolean)
        Setting("ios_deband_enabled", boolean)
        Setting("ios_interpolation_enabled", boolean)
        Setting("ios_brightness", integer)
        Setting("ios_contrast", integer)
        Setting("ios_saturation", integer)
        Setting("ios_gamma", integer)
        Setting("exo_native_memory_enabled", boolean, PlayerPreferencePolicy.bufferSync)
        Setting("night_mode", text)
        Setting("map_dv7_to_hevc", boolean)
        Setting("tunneling_enabled", boolean)
        Setting("vod_cache_enabled", boolean, PlayerPreferencePolicy.bufferSync)
        Setting("vod_cache_size_mode", text, PlayerPreferencePolicy.bufferSync)
        Setting("vod_cache_size_mb", integer, PlayerPreferencePolicy.bufferSync)
        Setting("buffer_engine_enabled", boolean, PlayerPreferencePolicy.bufferSync)
        Setting("min_buffer_ms", integer, PlayerPreferencePolicy.bufferSync)
        Setting("max_buffer_ms", integer, PlayerPreferencePolicy.bufferSync)
        Setting("buffer_for_playback_ms", integer, PlayerPreferencePolicy.bufferSync)
        Setting("buffer_for_playback_after_rebuffer_ms", integer, PlayerPreferencePolicy.bufferSync)
        Setting("back_buffer_duration_ms", integer, PlayerPreferencePolicy.bufferSync)
        Setting("target_buffer_size_mb", integer, PlayerPreferencePolicy.bufferSync)
        Setting("libass_render_type", text)
        Setting("libass_render_mode", text, PlayerPreferencePolicy.desktopSubtitleSync)
    }

    private val chaptersEnabled = Setting("android_exo_chapters_enabled", boolean)
    fun loadChaptersEnabled(): Boolean? = chaptersEnabled.load()
    fun saveChaptersEnabled(enabled: Boolean) = chaptersEnabled.save(enabled)

    private val chapterTitleEnabled = Setting("chapter_title_enabled", boolean)
    fun loadChapterTitleEnabled(): Boolean? = chapterTitleEnabled.load()
    fun saveChapterTitleEnabled(enabled: Boolean) = chapterTitleEnabled.save(enabled)

    private val rememberAudioDelayPerDevice = Setting("remember_audio_delay_per_device", boolean)
    fun loadRememberAudioDelayPerDevice(): Boolean? = rememberAudioDelayPerDevice.load()
    fun saveRememberAudioDelayPerDevice(enabled: Boolean) = rememberAudioDelayPerDevice.save(enabled)

    private val persistAudioAmplification = Setting("persist_audio_amplification", boolean)
    fun loadPersistAudioAmplification(): Boolean? = persistAudioAmplification.load()
    fun savePersistAudioAmplification(enabled: Boolean) = persistAudioAmplification.save(enabled)

    private val audioAmplificationDb = Setting("audio_amplification_db", integer)
    fun loadAudioAmplificationDb(): Int? = audioAmplificationDb.load()
    fun saveAudioAmplificationDb(db: Int) = audioAmplificationDb.save(db)

    private val downmixEnabled = Setting("downmix_enabled", boolean)
    fun loadDownmixEnabled(): Boolean? = downmixEnabled.load()
    fun saveDownmixEnabled(enabled: Boolean) = downmixEnabled.save(enabled)

    private val audioOutputChannels = Setting("audio_output_channels", text)
    fun loadAudioOutputChannels(): String? = audioOutputChannels.load()
    fun saveAudioOutputChannels(value: String) = audioOutputChannels.save(value)

    private val maintainOriginalAudioOnDownmix = Setting("maintain_original_audio_on_downmix", boolean)
    fun loadMaintainOriginalAudioOnDownmix(): Boolean? = maintainOriginalAudioOnDownmix.load()
    fun saveMaintainOriginalAudioOnDownmix(enabled: Boolean) = maintainOriginalAudioOnDownmix.save(enabled)

    private val centerMixLevelDb = Setting("center_mix_level_db", integer)
    fun loadCenterMixLevelDb(): Int? = centerMixLevelDb.load()
    fun saveCenterMixLevelDb(db: Int) = centerMixLevelDb.save(db)

    private val decoderPriority = Setting("decoder_priority", integer)
    fun loadDecoderPriority(): Int? = decoderPriority.load()
    fun saveDecoderPriority(priority: Int) = decoderPriority.save(priority)

    private val streamAutoPlayMode = Setting("stream_auto_play_mode", text)
    fun loadStreamAutoPlayMode(): String? = streamAutoPlayMode.load()
    fun saveStreamAutoPlayMode(mode: String) = streamAutoPlayMode.save(mode)

    private val streamAutoPlaySource = Setting("stream_auto_play_source", text)
    fun loadStreamAutoPlaySource(): String? = streamAutoPlaySource.load()
    fun saveStreamAutoPlaySource(source: String) = streamAutoPlaySource.save(source)

    private val streamAutoPlaySelectedAddons = Setting("stream_auto_play_selected_addons", stringSet)
    fun loadStreamAutoPlaySelectedAddons(): Set<String>? = streamAutoPlaySelectedAddons.load()
    fun saveStreamAutoPlaySelectedAddons(addons: Set<String>) = streamAutoPlaySelectedAddons.save(addons)

    private val streamAutoPlaySelectedPlugins = Setting("stream_auto_play_selected_plugins", stringSet)
    fun loadStreamAutoPlaySelectedPlugins(): Set<String>? = streamAutoPlaySelectedPlugins.load()
    fun saveStreamAutoPlaySelectedPlugins(plugins: Set<String>) = streamAutoPlaySelectedPlugins.save(plugins)

    private val streamAutoPlayRegex = Setting("stream_auto_play_regex", text)
    fun loadStreamAutoPlayRegex(): String? = streamAutoPlayRegex.load()
    fun saveStreamAutoPlayRegex(regex: String) = streamAutoPlayRegex.save(regex)

    private val streamAutoPlayTimeoutSeconds = Setting("stream_auto_play_timeout_seconds", integer)
    fun loadStreamAutoPlayTimeoutSeconds(): Int? = streamAutoPlayTimeoutSeconds.load()
    fun saveStreamAutoPlayTimeoutSeconds(seconds: Int) = streamAutoPlayTimeoutSeconds.save(seconds)

    private val skipIntroEnabled = Setting("skip_intro_enabled", boolean)
    fun loadSkipIntroEnabled(): Boolean? = skipIntroEnabled.load()
    fun saveSkipIntroEnabled(enabled: Boolean) = skipIntroEnabled.save(enabled)

    private val autoSkipMovieCredits = Setting("auto_skip_movie_credits", boolean)
    fun loadAutoSkipMovieCredits(): Boolean? = autoSkipMovieCredits.load()
    fun saveAutoSkipMovieCredits(enabled: Boolean) = autoSkipMovieCredits.save(enabled)

    private val autoSkipSegmentTypes = Setting("auto_skip_segment_types", stringSet)
    fun loadAutoSkipSegmentTypes(): Set<String>? = autoSkipSegmentTypes.load()
    fun saveAutoSkipSegmentTypes(segmentTypes: Set<String>) = autoSkipSegmentTypes.save(segmentTypes)

    private val autoSkipPostCredits = Setting("auto_skip_post_credits", boolean)
    fun loadAutoSkipPostCredits(): Boolean? = autoSkipPostCredits.load()
    fun saveAutoSkipPostCredits(enabled: Boolean) = autoSkipPostCredits.save(enabled)

    private val animeSkipEnabled = Setting("animeskip_enabled", boolean)
    fun loadAnimeSkipEnabled(): Boolean? = animeSkipEnabled.load()
    fun saveAnimeSkipEnabled(enabled: Boolean) = animeSkipEnabled.save(enabled)

    private val animeSkipClientId = Setting("animeskip_client_id", text)
    fun loadAnimeSkipClientId(): String? = animeSkipClientId.load()
    fun saveAnimeSkipClientId(clientId: String) = animeSkipClientId.save(clientId)

    private val introDbApiKey = Setting("introdb_api_key", text, PlayerSettingSync.IMPORT_ONLY)
    fun loadIntroDbApiKey(): String? = introDbApiKey.load()
    fun saveIntroDbApiKey(apiKey: String) = introDbApiKey.save(apiKey)

    private val introSubmitEnabled =
        Setting("intro_submit_enabled", boolean, PlayerPreferencePolicy.introSubmitSync)
    fun loadIntroSubmitEnabled(): Boolean? = introSubmitEnabled.load()
    fun saveIntroSubmitEnabled(enabled: Boolean) = introSubmitEnabled.save(enabled)

    private val streamAutoPlayNextEpisodeEnabled = Setting("stream_auto_play_next_episode_enabled", boolean)
    fun loadStreamAutoPlayNextEpisodeEnabled(): Boolean? = streamAutoPlayNextEpisodeEnabled.load()
    fun saveStreamAutoPlayNextEpisodeEnabled(enabled: Boolean) = streamAutoPlayNextEpisodeEnabled.save(enabled)

    private val streamAutoPlayNextEpisodeFallbackEnabled =
        Setting("stream_auto_play_next_episode_fallback_enabled", boolean)
    fun loadStreamAutoPlayNextEpisodeFallbackEnabled(): Boolean? = streamAutoPlayNextEpisodeFallbackEnabled.load()
    fun saveStreamAutoPlayNextEpisodeFallbackEnabled(enabled: Boolean) =
        streamAutoPlayNextEpisodeFallbackEnabled.save(enabled)

    private val streamAutoPlayPreferBingeGroup = Setting("stream_auto_play_prefer_binge_group", boolean)
    fun loadStreamAutoPlayPreferBingeGroup(): Boolean? = streamAutoPlayPreferBingeGroup.load()
    fun saveStreamAutoPlayPreferBingeGroup(enabled: Boolean) = streamAutoPlayPreferBingeGroup.save(enabled)

    private val streamAutoPlayReuseBingeGroup = Setting("stream_auto_play_reuse_binge_group", boolean)
    fun loadStreamAutoPlayReuseBingeGroup(): Boolean? = streamAutoPlayReuseBingeGroup.load()
    fun saveStreamAutoPlayReuseBingeGroup(enabled: Boolean) = streamAutoPlayReuseBingeGroup.save(enabled)

    private val nextEpisodeThresholdMode = Setting("next_episode_threshold_mode", text)
    fun loadNextEpisodeThresholdMode(): String? = nextEpisodeThresholdMode.load()
    fun saveNextEpisodeThresholdMode(mode: String) = nextEpisodeThresholdMode.save(mode)

    private val nextEpisodeThresholdPercent = Setting("next_episode_threshold_percent_v2", decimal)
    fun loadNextEpisodeThresholdPercent(): Float? = nextEpisodeThresholdPercent.load()
    fun saveNextEpisodeThresholdPercent(percent: Float) = nextEpisodeThresholdPercent.save(percent)

    private val nextEpisodeThresholdMinutesBeforeEnd =
        Setting("next_episode_threshold_minutes_before_end_v2", decimal)
    fun loadNextEpisodeThresholdMinutesBeforeEnd(): Float? = nextEpisodeThresholdMinutesBeforeEnd.load()
    fun saveNextEpisodeThresholdMinutesBeforeEnd(minutes: Float) =
        nextEpisodeThresholdMinutesBeforeEnd.save(minutes)

    private val preloadNextEpisodeSources = Setting("preload_next_episode_sources", boolean)
    fun loadPreloadNextEpisodeSources(): Boolean? = preloadNextEpisodeSources.load()
    fun savePreloadNextEpisodeSources(enabled: Boolean) = preloadNextEpisodeSources.save(enabled)

    private val stillWatchingEnabled = Setting("still_watching_enabled", boolean)
    fun loadStillWatchingEnabled(): Boolean? = stillWatchingEnabled.load()
    fun saveStillWatchingEnabled(enabled: Boolean) = stillWatchingEnabled.save(enabled)

    private val stillWatchingEpisodeThreshold = Setting("still_watching_episode_threshold", integer)
    fun loadStillWatchingEpisodeThreshold(): Int? = stillWatchingEpisodeThreshold.load()
    fun saveStillWatchingEpisodeThreshold(threshold: Int) = stillWatchingEpisodeThreshold.save(threshold)

    private val useLibass = Setting("use_libass", boolean)
    fun loadUseLibass(): Boolean? = useLibass.load()
    fun saveUseLibass(enabled: Boolean) = useLibass.save(enabled)

    private val libassRenderScale =
        Setting("libass_render_scale", text, PlayerPreferencePolicy.desktopSubtitleSync)
    fun loadLibassRenderScale(): String? = libassRenderScale.load()
    fun saveLibassRenderScale(scale: String) = libassRenderScale.save(scale)

    private val nvidiaRtxSuperResolutionEnabled = Setting("nvidia_rtx_super_resolution_enabled", boolean)
    fun loadNvidiaRtxSuperResolutionEnabled(): Boolean? = nvidiaRtxSuperResolutionEnabled.load()
    fun saveNvidiaRtxSuperResolutionEnabled(enabled: Boolean) = nvidiaRtxSuperResolutionEnabled.save(enabled)

    private val nvidiaRtxHdrEnabled = Setting("nvidia_rtx_hdr_enabled", boolean)
    fun loadNvidiaRtxHdrEnabled(): Boolean? = nvidiaRtxHdrEnabled.load()
    fun saveNvidiaRtxHdrEnabled(enabled: Boolean) = nvidiaRtxHdrEnabled.save(enabled)
}

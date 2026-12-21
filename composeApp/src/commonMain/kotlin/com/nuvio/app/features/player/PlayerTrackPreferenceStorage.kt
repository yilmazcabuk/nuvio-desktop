package com.nuvio.app.features.player

import com.nuvio.app.core.storage.PlatformPreferences
import com.nuvio.app.core.storage.ProfileScopedKey

internal expect object PlayerTrackPreferenceStorage : PlayerTrackPreferences

private const val subtitleTypeKey = "subtitle_type"
private const val subtitleLanguageKey = "subtitle_language"
private const val subtitleNameKey = "subtitle_name"
private const val subtitleTrackIdKey = "subtitle_track_id"
private const val subtitleIsForcedKey = "subtitle_is_forced"
private const val addonSubtitleIdKey = "addon_subtitle_id"
private const val addonSubtitleUrlKey = "addon_subtitle_url"
private const val addonSubtitleItemIdKey = "addon_subtitle_item_id"
private const val addonSubtitleAddonNameKey = "addon_subtitle_addon_name"
private const val audioLanguageKey = "audio_language"
private const val audioNameKey = "audio_name"
private const val audioTrackIdKey = "audio_track_id"
private const val subtitleDelayMsKey = "subtitle_delay_ms"
private const val audioDelayMsKey = "audio_delay_ms"

internal open class PlayerTrackPreferences(
    private val platform: PlayerPreferencePlatform,
    protected val store: PlatformPreferences = PlatformPreferences("nuvio_player_track_preferences"),
) {
    fun load(contentId: String): PersistedPlayerTrackPreference? {
        val id = contentId.normalizedStorageId() ?: return null
        val preference = PersistedPlayerTrackPreference(
            subtitleType = loadString(subtitleTypeKey, id),
            subtitleLanguage = loadString(subtitleLanguageKey, id),
            subtitleName = loadString(subtitleNameKey, id),
            subtitleTrackId = loadString(subtitleTrackIdKey, id),
            subtitleIsForced = store.getBoolean(scopedKey(subtitleIsForcedKey, id)),
            addonSubtitleId = loadString(addonSubtitleIdKey, id),
            addonSubtitleUrl = loadString(addonSubtitleUrlKey, id),
            addonSubtitleItemId = loadString(addonSubtitleItemIdKey, id),
            addonSubtitleAddonName = loadString(addonSubtitleAddonNameKey, id),
            audioLanguage = loadString(audioLanguageKey, id),
            audioName = loadString(audioNameKey, id),
            audioTrackId = loadString(audioTrackIdKey, id),
        )
        // Desktop requires a track identifier or label. Mobile also accepts a lone forced flag.
        val empty = if (platform == PlayerPreferencePlatform.DESKTOP) {
            PersistedPlayerTrackPreference(subtitleIsForced = preference.subtitleIsForced)
        } else {
            PersistedPlayerTrackPreference()
        }
        return preference.takeUnless { it == empty }
    }

    fun save(contentId: String, preference: PersistedPlayerTrackPreference) {
        val id = contentId.normalizedStorageId() ?: return
        val fields = mapOf(
            scopedKey(subtitleTypeKey, id) to preference.subtitleType,
            scopedKey(subtitleLanguageKey, id) to preference.subtitleLanguage,
            scopedKey(subtitleNameKey, id) to preference.subtitleName,
            scopedKey(subtitleTrackIdKey, id) to preference.subtitleTrackId,
            scopedKey(addonSubtitleIdKey, id) to preference.addonSubtitleId,
            scopedKey(addonSubtitleUrlKey, id) to preference.addonSubtitleUrl,
            scopedKey(addonSubtitleItemIdKey, id) to preference.addonSubtitleItemId,
            scopedKey(addonSubtitleAddonNameKey, id) to preference.addonSubtitleAddonName,
            scopedKey(audioLanguageKey, id) to preference.audioLanguage,
            scopedKey(audioNameKey, id) to preference.audioName,
            scopedKey(audioTrackIdKey, id) to preference.audioTrackId,
        ).mapValues { (_, value) -> value?.takeIf(String::isNotBlank) }
        writeTrack(fields, scopedKey(subtitleIsForcedKey, id), preference.subtitleIsForced)
    }

    protected open fun writeTrack(fields: Map<String, String?>, forcedKey: String, forced: Boolean?) {
        fields.forEach { (key, value) -> store.putString(key, value) }
        if (forced == null) store.remove(forcedKey) else store.putBoolean(forcedKey, forced)
    }

    fun loadSubtitleDelayMs(videoId: String): Int? {
        val id = videoId.normalizedStorageId() ?: return null
        return store.getInt(scopedKey(subtitleDelayMsKey, id))
    }

    fun saveSubtitleDelayMs(videoId: String, delayMs: Int) {
        val id = videoId.normalizedStorageId() ?: return
        store.putInt(
            scopedKey(subtitleDelayMsKey, id),
            delayMs.coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS),
        )
    }

    fun loadAudioDelayMs(audioOutputKey: String): Int? {
        val id = audioOutputKey.normalizedStorageId() ?: return null
        return store.getInt(scopedKey(audioDelayMsKey, id))
    }

    fun saveAudioDelayMs(audioOutputKey: String, delayMs: Int) {
        val id = audioOutputKey.normalizedStorageId() ?: return
        val key = scopedKey(audioDelayMsKey, id)
        if (delayMs == 0 && platform != PlayerPreferencePlatform.DESKTOP) {
            store.remove(key)
        } else {
            store.putInt(key, delayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS))
        }
    }

    private fun loadString(field: String, contentId: String): String? =
        store.getString(scopedKey(field, contentId))?.takeIf { it.isNotBlank() }

    private fun scopedKey(field: String, contentId: String): String =
        ProfileScopedKey.of("$field|$contentId")

    private fun String.normalizedStorageId(): String? =
        trim().takeIf { it.isNotBlank() }
}

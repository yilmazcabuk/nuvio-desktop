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
private const val secondarySubtitleTypeKey = "secondary_subtitle_type"
private const val secondarySubtitleLanguageKey = "secondary_subtitle_language"
private const val secondarySubtitleNameKey = "secondary_subtitle_name"
private const val secondarySubtitleTrackIdKey = "secondary_subtitle_track_id"
private const val secondarySubtitleIsForcedKey = "secondary_subtitle_is_forced"
private const val secondaryAddonSubtitleIdKey = "secondary_addon_subtitle_id"
private const val secondaryAddonSubtitleUrlKey = "secondary_addon_subtitle_url"
private const val secondaryAddonSubtitleItemIdKey = "secondary_addon_subtitle_item_id"
private const val secondaryAddonSubtitleAddonNameKey = "secondary_addon_subtitle_addon_name"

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
            secondarySubtitleType = loadString(secondarySubtitleTypeKey, id),
            secondarySubtitleLanguage = loadString(secondarySubtitleLanguageKey, id),
            secondarySubtitleName = loadString(secondarySubtitleNameKey, id),
            secondarySubtitleTrackId = loadString(secondarySubtitleTrackIdKey, id),
            secondarySubtitleIsForced = store.getBoolean(scopedKey(secondarySubtitleIsForcedKey, id)),
            secondaryAddonSubtitleId = loadString(secondaryAddonSubtitleIdKey, id),
            secondaryAddonSubtitleUrl = loadString(secondaryAddonSubtitleUrlKey, id),
            secondaryAddonSubtitleItemId = loadString(secondaryAddonSubtitleItemIdKey, id),
            secondaryAddonSubtitleAddonName = loadString(secondaryAddonSubtitleAddonNameKey, id),
        )
        return platform.selectedTracks(preference)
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
            scopedKey(secondarySubtitleTypeKey, id) to preference.secondarySubtitleType,
            scopedKey(secondarySubtitleLanguageKey, id) to preference.secondarySubtitleLanguage,
            scopedKey(secondarySubtitleNameKey, id) to preference.secondarySubtitleName,
            scopedKey(secondarySubtitleTrackIdKey, id) to preference.secondarySubtitleTrackId,
            scopedKey(secondaryAddonSubtitleIdKey, id) to preference.secondaryAddonSubtitleId,
            scopedKey(secondaryAddonSubtitleUrlKey, id) to preference.secondaryAddonSubtitleUrl,
            scopedKey(secondaryAddonSubtitleItemIdKey, id) to preference.secondaryAddonSubtitleItemId,
            scopedKey(secondaryAddonSubtitleAddonNameKey, id) to preference.secondaryAddonSubtitleAddonName,
        ).mapValues { (_, value) -> value?.takeIf(String::isNotBlank) }
        writeTrack(
            fields = fields,
            booleans = mapOf(
                scopedKey(subtitleIsForcedKey, id) to preference.subtitleIsForced,
                scopedKey(secondarySubtitleIsForcedKey, id) to preference.secondarySubtitleIsForced,
            ),
        )
    }

    protected open fun writeTrack(fields: Map<String, String?>, booleans: Map<String, Boolean?>) {
        fields.forEach { (key, value) -> store.putString(key, value) }
        booleans.forEach { (key, value) ->
            if (value == null) store.remove(key) else store.putBoolean(key, value)
        }
    }

    fun loadSubtitleDelayMs(videoId: String): Int? {
        val id = videoId.normalizedStorageId() ?: return null
        return store.getInt(scopedKey(subtitleDelayMsKey, id))
    }

    fun saveSubtitleDelayMs(videoId: String, delayMs: Int) {
        val id = videoId.normalizedStorageId() ?: return
        store.putInt(
            scopedKey(subtitleDelayMsKey, id),
            boundedSubtitleDelayMs(delayMs),
        )
    }

    fun loadAudioDelayMs(audioOutputKey: String): Int? {
        val id = audioOutputKey.normalizedStorageId() ?: return null
        return store.getInt(scopedKey(audioDelayMsKey, id))
    }

    fun saveAudioDelayMs(audioOutputKey: String, delayMs: Int) {
        val id = audioOutputKey.normalizedStorageId() ?: return
        val key = scopedKey(audioDelayMsKey, id)
        val value = platform.audioDelayPreference(delayMs)
        if (value == null) store.remove(key) else store.putInt(key, value)
    }

    private fun loadString(field: String, contentId: String): String? =
        store.getString(scopedKey(field, contentId))?.takeIf { it.isNotBlank() }

    private fun scopedKey(field: String, contentId: String): String =
        ProfileScopedKey.of("$field|$contentId")

    private fun String.normalizedStorageId(): String? =
        trim().takeIf { it.isNotBlank() }
}

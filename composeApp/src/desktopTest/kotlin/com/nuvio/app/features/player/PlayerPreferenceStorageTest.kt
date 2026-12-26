package com.nuvio.app.features.player

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.PlatformPreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncFloat
import com.nuvio.app.core.sync.encodeSyncInt
import com.nuvio.app.core.sync.encodeSyncString
import com.nuvio.app.core.sync.encodeSyncStringSet
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

class PlayerPreferenceStorageTest {
    @Test
    fun replacementUsesExistingTypedKeysAndLeavesLocalSettingsAlone() = withStore { store ->
        val preferences = PlayerSettingsPreferences(store)
        val payload = buildJsonObject {
            put("hold_to_speed_value", encodeSyncFloat(1.25f))
            put("show_loading_overlay", encodeSyncBoolean(false))
            put("android_playback_engine", encodeSyncString("Auto"))
            put("ios_brightness", encodeSyncInt(20))
            put("subtitle_outline_width", encodeSyncInt(3))
            put("preferred_audio_language", encodeSyncString("fr"))
            put("stream_auto_play_selected_addons", encodeSyncStringSet(setOf("two", "one")))
        }
        preferences.savePlaybackBrightness(0.4f)
        preferences.saveUseLegacyPlayerLayout(true)
        preferences.saveShowPlayerLoadingStatus(true)
        preferences.saveSecondaryPreferredAudioLanguage("tr")
        preferences.saveSecondaryPreferredAudioLanguage(" ")
        assertNull(preferences.loadSecondaryPreferredAudioLanguage())
        preferences.replaceFromSyncPayload(payload)

        assertNull(preferences.loadShowPlayerLoadingStatus())
        assertEquals(payload, preferences.exportToSyncPayload())
        assertEquals(0.4f, store.getFloat(ProfileScopedKey.of("playback_brightness")))
        assertEquals(true, preferences.loadUseLegacyPlayerLayout())
        assertEquals("fr", store.getString(ProfileScopedKey.of("preferred_audio_language")))
        assertEquals(false, preferences.loadShowLoadingOverlay())
        assertEquals(1.25f, preferences.loadHoldToSpeedValue())
        assertEquals(3, preferences.loadSubtitleOutlineWidth())
        assertEquals(setOf("two", "one"), preferences.loadStreamAutoPlaySelectedAddons())
    }

    @Test
    fun syncKeepsWindowsImportExportAndClearingBehavior() = withStore { store ->
        val settings = PlayerSettingsPreferences(store)
        settings.saveExternalPlayerId("local")
        settings.saveExternalPlayerSendSkipSegments(true)
        store.putInt(ProfileScopedKey.of("vod_cache_size_mb"), 1)
        settings.saveLibassRenderScale("2x")
        settings.saveUseLibass(true)
        settings.saveIntroDbApiKey("local")
        settings.saveIntroSubmitEnabled(true)
        val externalKey = "desktop_external_player_id"
        assertEquals("local", store.getString(ProfileScopedKey.of(externalKey)))
        assertEquals(
            buildJsonObject {
                put("external_player_send_skip_segments", encodeSyncBoolean(true))
                put("use_libass", encodeSyncBoolean(true))
                put("libass_render_scale", encodeSyncString("2x"))
            },
            settings.exportToSyncPayload(),
        )
        settings.replaceFromSyncPayload(buildJsonObject {
            put("introdb_api_key", encodeSyncString("remote"))
            put("intro_submit_enabled", encodeSyncBoolean(false))
            put("external_player_id", encodeSyncString("remote"))
            put("external_player_send_skip_segments", encodeSyncBoolean(false))
            put("vod_cache_size_mb", encodeSyncInt(900))
            put("use_libass", encodeSyncBoolean(false))
        })
        assertEquals("remote", settings.loadIntroDbApiKey())
        assertEquals(false, settings.loadIntroSubmitEnabled())
        assertEquals("local", settings.loadExternalPlayerId())
        assertEquals(false, settings.loadExternalPlayerSendSkipSegments())
        assertEquals(false, settings.loadUseLibass())
        assertNull(settings.loadLibassRenderScale())
        assertNull(store.getInt(ProfileScopedKey.of("vod_cache_size_mb")))
        settings.replaceFromSyncPayload(JsonObject(emptyMap()))
        assertEquals("remote", settings.loadIntroDbApiKey())
        assertEquals(false, settings.loadIntroSubmitEnabled())
    }

    @Test
    fun trackFieldsAndDelaysRespectWindowsStorageFormat() = withStore { store ->
        val tracks = PlayerTrackPreferences(store)
        val selection = PersistedPlayerTrackPreference(
            subtitleType = "ADDON",
            subtitleLanguage = "tr",
            subtitleName = "Turkish",
            subtitleTrackId = "track",
            subtitleIsForced = false,
            addonSubtitleId = "addon",
            addonSubtitleUrl = "file",
            addonSubtitleItemId = "episode",
            addonSubtitleAddonName = "Provider",
            audioLanguage = "en",
            audioName = "English",
            audioTrackId = "audio",
        )
        tracks.save(" item ", selection)
        assertEquals("en", store.getString(ProfileScopedKey.of("audio_language|item")))
        assertEquals(selection, tracks.load("item"))
        val forcedOnly = PersistedPlayerTrackPreference(subtitleIsForced = false)
        tracks.save("item", forcedOnly.copy(audioLanguage = " "))
        assertNull(store.getString(ProfileScopedKey.of("audio_language|item")))
        assertNull(tracks.load("item"))
        tracks.save("item", PersistedPlayerTrackPreference())
        assertNull(tracks.load("item"))

        tracks.saveSubtitleDelayMs(" item ", Int.MIN_VALUE)
        tracks.saveAudioDelayMs(" speaker ", Int.MAX_VALUE)
        assertEquals(SUBTITLE_DELAY_MIN_MS, tracks.loadSubtitleDelayMs("item"))
        assertEquals(AUDIO_DELAY_MAX_MS, tracks.loadAudioDelayMs("speaker"))
        tracks.saveAudioDelayMs("speaker", 0)
        assertEquals(0, tracks.loadAudioDelayMs("speaker"))
    }

    @Test
    fun secondarySubtitlePreferencesPersistIndependentlyFromPrimary() = withStore { store ->
        val tracks = PlayerTrackPreferences(store)
        val primary = SubtitleTrack(index = 0, id = "sub-en", label = "English", language = "en")
        val secondaryInternal = SubtitleTrack(index = 1, id = "sub-tr", label = "Turkish", language = "tr")
        val secondaryAddon = AddonSubtitle(
            id = "os-tr-1",
            url = "https://subs.example/tr.srt",
            language = "tr",
            display = "Turkish (OpenSubtitles)",
            addonName = "OpenSubtitles",
        )

        val withBothInternal = PersistedPlayerTrackPreference()
            .withInternalSubtitle(primary)
            .withSecondaryInternalSubtitle(secondaryInternal)
        tracks.save("series-1", withBothInternal)
        val loadedInternal = tracks.load("series-1")
        assertEquals(withBothInternal, loadedInternal)
        assertEquals("tr", loadedInternal?.asSecondarySubtitlePreference()?.subtitleLanguage)
        assertEquals("sub-tr", loadedInternal?.asSecondarySubtitlePreference()?.subtitleTrackId)

        val withSecondaryAddon = loadedInternal!!.withSecondaryAddonSubtitle(secondaryAddon, "ep-1")
        tracks.save("series-1", withSecondaryAddon)
        val loadedAddon = tracks.load("series-1")
        assertEquals(withSecondaryAddon, loadedAddon)
        assertEquals("en", loadedAddon?.subtitleLanguage)
        assertEquals(
            "https://subs.example/tr.srt",
            persistedAddonSubtitleUrlForItem(loadedAddon!!.asSecondarySubtitlePreference(), "ep-1"),
        )
        assertNull(persistedAddonSubtitleUrlForItem(loadedAddon.asSecondarySubtitlePreference(), "ep-2"))

        val withSecondaryDisabled = loadedAddon.withSecondaryInternalSubtitle(null)
        tracks.save("series-1", withSecondaryDisabled)
        val loadedDisabled = tracks.load("series-1")
        assertEquals(PersistedSubtitleSelectionType.INTERNAL, loadedDisabled?.subtitleType)
        assertEquals(PersistedSubtitleSelectionType.DISABLED, loadedDisabled?.secondarySubtitleType)
        assertNull(loadedDisabled?.secondarySubtitleLanguage)
        assertNull(loadedDisabled?.secondaryAddonSubtitleUrl)
    }

    private fun withStore(check: (PlatformPreferences) -> Unit) {
        val name = "player-test-${UUID.randomUUID()}"
        try {
            check(PlatformPreferences(name))
        } finally {
            Files.deleteIfExists(DesktopStorage.rootDir.resolve("$name.properties"))
        }
    }
}

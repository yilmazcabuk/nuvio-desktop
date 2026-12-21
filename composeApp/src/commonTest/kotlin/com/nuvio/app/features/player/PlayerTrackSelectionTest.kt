package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerTrackSelectionTest {

    @Test
    fun preferredOnlyFilteringRemovesNonPreferredAddons() {
        val subtitles = listOf(
            addonSubtitle(id = "english", language = "en"),
            addonSubtitle(id = "japanese", language = "ja"),
        )
        val settings = PlayerSettingsUiState(
            preferredSubtitleLanguage = "en",
            subtitleStyle = SubtitleStyleState.DEFAULT.copy(showOnlyPreferredLanguages = true),
        )

        val visibleSubtitles = filterAddonSubtitlesForSettings(
            subtitles = subtitles,
            settings = settings,
        )

        assertEquals(listOf("english"), visibleSubtitles.map { it.id })
    }

    @Test
    fun preferredOnlyFilteringKeepsSubtitlesWithoutALanguage() {
        val subtitles = listOf(
            addonSubtitle(id = "english", language = "en"),
            addonSubtitle(id = "japanese", language = "ja"),
            addonSubtitle(id = "untagged", language = ""),
            addonSubtitle(id = "undetermined", language = "und"),
        )
        val settings = PlayerSettingsUiState(
            preferredSubtitleLanguage = "en",
            subtitleStyle = SubtitleStyleState.DEFAULT.copy(showOnlyPreferredLanguages = true),
        )

        val visibleSubtitles = filterAddonSubtitlesForSettings(subtitles = subtitles, settings = settings)

        assertEquals(listOf("english", "untagged", "undetermined"), visibleSubtitles.map { it.id })
    }

    @Test
    fun preferredOnlyFilteringIsOffWithoutAPreferredLanguage() {
        val subtitles = listOf(
            addonSubtitle(id = "english", language = "en"),
            addonSubtitle(id = "japanese", language = "ja"),
        )
        val settings = PlayerSettingsUiState(
            preferredSubtitleLanguage = SubtitleLanguageOption.NONE,
            secondaryPreferredSubtitleLanguage = null,
            subtitleStyle = SubtitleStyleState.DEFAULT.copy(showOnlyPreferredLanguages = true),
        )

        val visibleSubtitles = filterAddonSubtitlesForSettings(subtitles = subtitles, settings = settings)

        assertEquals(listOf("english", "japanese"), visibleSubtitles.map { it.id })
        assertEquals(false, hasPreferredSubtitleLanguage(SubtitleLanguageOption.NONE, null))
        assertEquals(true, hasPreferredSubtitleLanguage(SubtitleLanguageOption.NONE, "fr"))
    }

    @Test
    fun forcedToggleKeepsPreferredLanguagesForAddonFiltering() {
        val subtitles = listOf(
            addonSubtitle(id = "japanese", language = "ja"),
            addonSubtitle(id = "french", language = "fr"),
            addonSubtitle(id = "english", language = "en"),
        )
        val settings = PlayerSettingsUiState(
            preferredSubtitleLanguage = "en",
            secondaryPreferredSubtitleLanguage = "fr",
            subtitleStyle = SubtitleStyleState.DEFAULT.copy(
                useForcedSubtitles = true,
                showOnlyPreferredLanguages = true,
            ),
        )

        val visibleSubtitles = filterAddonSubtitlesForSettings(
            subtitles = subtitles,
            settings = settings,
        )

        assertEquals(listOf("french", "english"), visibleSubtitles.map { it.id })
    }

    private fun addonSubtitle(
        id: String,
        language: String,
        url: String = "https://example.com/$id.srt",
    ) = AddonSubtitle(
        id = id,
        url = url,
        language = language,
        display = id,
        addonName = "Addon",
    )
}

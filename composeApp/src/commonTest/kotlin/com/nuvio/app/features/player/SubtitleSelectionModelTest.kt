package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleSelectionModelTest {

    @Test
    fun structureKeyIgnoresSelectionSoTheListDoesNotRebuildOnToggle() {
        val unselected = subtitleTrack(index = 0, language = "en", label = "English")
        val selected = unselected.copy(isSelected = true)

        assertEquals(subtitleTracksStructureKey(listOf(unselected)), subtitleTracksStructureKey(listOf(selected)))
    }

    @Test
    fun emptySubtitleRailSaysNoSubtitlesWhenNoLanguagesAreAvailable() {
        assertEquals(
            SubtitleOptionsRailEmptyContent.NO_SUBTITLES,
            subtitleOptionsRailEmptyContent(
                selectedLanguageKey = SubtitleOffLanguageKey,
                hasAvailableLanguages = false,
                isLoadingAddonSubtitles = false,
            ),
        )
    }

    @Test
    fun emptySubtitleRailShowsLoadingWhileBackgroundFetchRuns() {
        assertEquals(
            SubtitleOptionsRailEmptyContent.LOADING,
            subtitleOptionsRailEmptyContent(
                selectedLanguageKey = SubtitleOffLanguageKey,
                hasAvailableLanguages = false,
                isLoadingAddonSubtitles = true,
            ),
        )
    }

    @Test
    fun subtitleRailShowsNoneWhenOffIsSelectedAndLanguagesExist() {
        assertEquals(
            SubtitleOptionsRailEmptyContent.NONE,
            subtitleOptionsRailEmptyContent(
                selectedLanguageKey = SubtitleOffLanguageKey,
                hasAvailableLanguages = true,
                isLoadingAddonSubtitles = false,
            ),
        )
    }

    private fun subtitleTrack(
        index: Int,
        language: String,
        label: String = "Track $index",
    ) = SubtitleTrack(
        index = index,
        id = "track-$index",
        label = label,
        language = language,
    )
}

package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddonSubtitleMatchingTest {
    private val original = AddonSubtitle("episode-1", "one.srt", "en", "English", "Preferred")
    private val saved = PersistedPlayerTrackPreference().withAddonSubtitle(original, "series|1|1")
    private val next = original.copy(id = "episode-2", url = "two.srt")

    @Test
    fun newEpisodeUsesCurrentResultsAndWaitsForTheSavedProvider() {
        assertNull(persistedAddonSubtitleUrlForItem(saved, "series|1|2"))
        assertNull(findPersistedAddonSubtitle(emptyList(), saved))
        assertFalse(canRestoreAddonSubtitleWhileLoading(null, saved))

        val fallback = next.copy(url = "fallback.srt", addonName = "Other")
        val first = findPersistedAddonSubtitle(listOf(fallback), saved)
        assertEquals(fallback, first)
        assertFalse(canRestoreAddonSubtitleWhileLoading(first, saved))

        val best = findPersistedAddonSubtitle(listOf(fallback, next), saved)
        assertEquals(next, best)
        assertTrue(canRestoreAddonSubtitleWhileLoading(best, saved))
    }

    @Test
    fun savedLanguageWinsOverProviderAndTrackOrder() {
        val french = next.copy(id = "fr", url = "french.srt", language = "fr", display = "French")
        val english = next.copy(addonName = "Other")
        assertEquals(english, findPersistedAddonSubtitle(listOf(french, english), saved))
        assertNull(findPersistedAddonSubtitle(listOf(french), saved))
    }
}

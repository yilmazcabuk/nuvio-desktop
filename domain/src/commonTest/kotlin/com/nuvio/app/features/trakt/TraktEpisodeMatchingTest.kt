package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TraktEpisodeMatchingTest {
    @Test
    fun uniqueTitleTakesPriorityOverPositionButRepeatedAndGenericTitlesDoNot() {
        val source = listOf(EpisodeMappingEntry(1, 1), EpisodeMappingEntry(2, 1))
        val target = listOf(EpisodeMappingEntry(1, 1, "Héllo-WORLD"), EpisodeMappingEntry(1, 2, "Episode 2"))
        fun select(title: String?, episodes: List<EpisodeMappingEntry>) =
            remapEpisodeBetweenLists(2, 1, null, title, source, episodes)

        assertEquals(target.first(), select("H llo WORLD", target))
        assertEquals(target.last(), select("Episode 2", target.reversed()))
        assertEquals(target.last(), select("H llo WORLD", target + target.first().copy(episode = 3)))
        assertNull(select(null, target.take(1)))
    }

    @Test
    fun prefersCompatibleShowIdAndFallsBackToEmbeddedVideoId() {
        assertEquals("tt42", resolveShowLookupId("tt42", "tt12:1:3"))
        assertEquals("tt12", resolveShowLookupId("tmdb:23", "tt12:1:3"))
        assertNull(resolveShowLookupId(null, "tmdb:23"))
    }
}

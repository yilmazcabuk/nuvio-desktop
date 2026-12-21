package com.nuvio.app.features.player

import com.nuvio.app.features.player.skip.NextEpisodeThresholdMode
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamAutoPlaySource
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NextEpisodePlaybackTest {
    @Test
    fun manualBingeGroupOnlyOverridesSourceFilters() {
        val settings = NextEpisodePlayback(
            StreamAutoPlayMode.MANUAL, StreamAutoPlaySource.ENABLED_PLUGINS_ONLY, setOf("addon"),
            setOf("plugin"), "1080p", autoPlayNext = false, allowNextFallback = true,
            preferBingeGroup = true, bingeGroup = "same",
        )
        assertTrue(settings.bingeGroupOnly)
        assertEquals(StreamAutoPlayMode.FIRST_STREAM, settings.mode)
        assertEquals(StreamAutoPlaySource.ALL_SOURCES, settings.source)
        assertEquals(emptySet(), settings.selectedAddons)
        assertEquals(emptySet(), settings.selectedPlugins)
        assertEquals("", settings.regex)
    }

    @Test
    fun sourcePreloadLeadIsBoundedEvenWithUnlimitedTimeout() {
        fun preload(position: Long, timeout: Int) = shouldPreloadNextEpisode(
            position, 1_000_000L, timeout, emptyList(), NextEpisodeThresholdMode.PERCENTAGE, 97f, 0f,
        )
        assertFalse(preload(939_999, Int.MAX_VALUE))
        assertTrue(preload(940_000, Int.MAX_VALUE))
        assertFalse(preload(959_999, 1))
        assertTrue(preload(960_000, 1))
    }

    @Test
    fun sourceIdentityAndSameAddonTorrentAreRemovedBeforeFallback() {
        val first = StreamItem(addonName = "One", addonId = "one", url = "first")
        val torrent = first.copy(url = null, infoHash = "a".repeat(40))
        val other = torrent.copy(addonId = "two")
        assertEquals(
            listOf(other),
            untriedPlayerSources(listOf(first, torrent, other), setOf("url:first"), "one", "A".repeat(40)),
        )
    }
}

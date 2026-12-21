package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UsenetReleaseHistoryTest {
    private var clock = 0L
    private val day = 86_400_000L
    private val matcher = MatchUsenetReleases({ it }, { it }, Char::isLetter) { error("no ranking") }
    private val history = UsenetReleaseHistory(emptyMap(), matcher, { it }, { clock })
    private val servers = listOf("nntps://first:secret@a.test:563/20?priority=1")

    @Test
    fun tracksProviderAddressesIgnoresCredentialsAndDistinguishesReposts() {
        val otherLogin = listOf("nntps://other:password@a.test:563/10")
        assertFalse(history.record("url", "name", 5_000_000, servers, "provider", day))
        assertTrue(history.record("url", "name", 5_000_000, servers, "missing-article", day))
        assertTrue(history.outcome("another", "Name", 5_999_999, otherLogin, day).failed)
        assertFalse(history.outcome("url", "name", 5_000_000, emptyList(), day).failed)
        assertFalse(history.outcome("url", "name", 5_000_000, servers, 4 * day).failed)
        assertTrue(history.record("url", "name", 5_000_000, servers, "blank-content", day))
        assertTrue(history.outcome("url", "name", 5_000_000, emptyList(), day).failed)
        clock = 31 * day
        assertFalse(history.outcome("url", "name", 5_000_000, servers, day).failed)
    }

    @Test
    fun successfulReplaysAreCoalescedAndExpireSoonerThanFailures() {
        assertTrue(history.recordPlayed("url", "movie", 1_000_000, servers))
        assertFalse(history.recordPlayed("url", "movie", 1_000_000, servers))
        clock = day
        assertTrue(history.recordPlayed("url", "movie", 1_000_000, servers))
        val restored = UsenetReleaseHistory(history.snapshot(), matcher, { it }, { clock })
        assertTrue(restored.outcome("url", null, null, servers).played)
        clock = 16 * day
        assertFalse(restored.outcome("url", null, null, servers).played)
    }

    @Test
    fun untriedBlankSiblingsGoLastAndDirectSuccessWins() {
        val streams = listOf("blank", "new", "played", "failed").map {
            StreamItem(name = it, addonName = "usenet", addonId = "u", nzbUrl = it)
        }
        val group = AddonStreamGroup("usenet", "u", streams)
        val ranked = arrangeUsenetHistory(
            listOf(group), "u", { it.name == "failed" }, { it.name == "played" }, true,
            sibling = { if (it.name == "new") null else SiblingOutcome(1, true, true) },
            label = { stream, _ -> stream },
        )
        assertEquals(listOf("played", "new", "blank", "failed"), ranked.single().streams.map { it.name })
    }

    @Test
    fun siblingMustBeAnotherEpisodeInTheSamePostingWindow() {
        val first = "Example.S01E01.1080p.WEB-DL-GROUP"
        val next = "Example.S01E02.1080p.WEB-DL-GROUP"
        history.record("url", first, 5_000_000, servers, "blank-content", day)
        assertNull(history.sibling(first, servers, day))
        assertEquals(SiblingOutcome(1, failed = true, blank = true), history.sibling(next, servers, day * 8))
        assertNull(history.sibling(next, servers, day * 20))
    }
}

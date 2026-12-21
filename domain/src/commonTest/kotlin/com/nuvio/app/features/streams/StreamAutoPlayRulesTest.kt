package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamAutoPlayRulesTest {
    @Test
    fun continuationPrefersTheNextEpisodeFilenameThenFallsBackToTheOriginalHash() {
        val continuation = StreamContinuation("series", "Example.S01E02.mkv", "ABC", season = 1, episode = 3)
        val sameHash = Candidate("other.mkv", bingeGroup = "series")
        val sameEpisode = Candidate("Example.S01E03.mkv", bingeGroup = "series")
        val anotherGroup = Candidate("Example.S01E03.mkv", bingeGroup = "another")
        fun select(vararg candidates: Candidate) =
            continuation.match(candidates.toList(), Candidate::name) { if (it == sameHash) "abc" else null }

        assertEquals(sameEpisode, select(anotherGroup, sameHash, sameEpisode))
        assertEquals(sameHash, select(anotherGroup, sameHash))
        assertEquals(null, select(anotherGroup))
    }

    private val rules = StreamAutoPlayRules<Candidate>(p2pEnabled = false) { it.name != "Unavailable" }

    @Test
    fun inaccessibleUsenetReleaseDoesNotDisplaceAnEligibleBingeGroup() {
        val first = Candidate("Unavailable", isUsenet = true)
        val second = Candidate("Other", playableDirectUrl = "https://example.test/other")
        val third = Candidate("Preferred", isUsenet = true, bingeGroup = "series")
        val decision = evaluate(listOf(first, second, third))
        assertEquals(third, decision.stream)
        assertEquals(listOf(third, second), decision.readyStreams)
    }

    @Test
    fun pendingDebridOnlyDelaysSelectionWhenNothingCanPlay() {
        val pending = Candidate("Torrent", needsLocalDebridResolve = true)
        val ready = Candidate("Ready", playableDirectUrl = "https://example.test")
        assertTrue(evaluate(listOf(pending)).hasPendingDebridCandidate)
        val decision = evaluate(listOf(pending, ready))
        assertFalse(decision.hasPendingDebridCandidate)
        assertEquals(ready, decision.stream)
    }

    private fun evaluate(candidates: List<Candidate>) = rules.evaluateAutoPlayStream(
        streams = candidates,
        mode = StreamAutoPlayMode.FIRST_STREAM,
        regexPattern = "",
        source = StreamAutoPlaySource.ALL_SOURCES,
        installedAddonNames = setOf("Example"),
        selectedAddons = emptySet(),
        selectedPlugins = emptySet(),
        preferredBingeGroup = "series",
        preferBingeGroupInSelection = true,
    )

    private data class Candidate(
        override val name: String,
        override val playableDirectUrl: String? = null,
        override val isUsenet: Boolean = false,
        override val bingeGroup: String? = null,
        override val needsLocalDebridResolve: Boolean = false,
    ) : AutoPlayCandidate {
        override val addonName = "Example"
        override val description: String? = null
        override val streamLabel = name
        override val isServerStream = false
        override val externalOpenUrl: String? = null
        override val shouldOpenExternally = false
        override val isDirectDebridStream = false
        override val isInstalledAddonStream = true
        override val isAddonDebridCandidate = needsLocalDebridResolve
        override val isCachedDebridTorrentStream = false
        override val p2pInfoHash: String? = null
        override val clientResolve: StreamClientResolve? = null
        override val debridCacheStatus: StreamDebridCacheStatus? = null
    }
}

package com.nuvio.app.features.player

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamAutoPlaySource
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class PrepareNextEpisodeTest {
    private val first = StreamItem(url = "first", addonName = "One", addonId = "one")
    private val second = StreamItem(url = "second", addonName = "Two", addonId = "two")
    private val playback = NextEpisodePlayback(
        StreamAutoPlayMode.FIRST_STREAM, StreamAutoPlaySource.ALL_SOURCES,
        emptySet(), emptySet(), "", true, true, false, null,
    )

    private inner class Sources(
        val failures: Set<StreamItem> = emptySet(),
    ) : NextEpisodeSources<String> {
        override val updates = MutableStateFlow(NextEpisodeStreams(emptyList(), isAnyLoading = true))
        val refreshes = mutableListOf<Boolean>()
        override fun load(forceRefresh: Boolean) { refreshes += forceRefresh }
        override fun current() = updates.value
        override fun coordinator(playback: NextEpisodePlayback) = NextEpisodeStreamSelectionCoordinator(
            selectAfterDelay = { it.firstOrNull() },
            selectPreferred = { streams -> streams.find { it == second } },
        )
        override suspend fun resolve(stream: StreamItem) = if (stream in failures) {
            PlayerSourceResolveAttempt.Failed(stream.addonId)
        } else {
            PlayerSourceResolveAttempt.Resolved(stream)
        }
        override fun nextCandidate(failed: StreamItem, triedKeys: Set<String>) = second.takeUnless { failed == second }
        fun offer(vararg streams: StreamItem, loading: Boolean) {
            updates.value = NextEpisodeStreams(listOf(AddonStreamGroup("Test", "id", streams.toList(), loading)))
        }
    }

    @Test
    fun preferredCandidateCanWinBeforeTimeout() = runTest {
        val sources = Sources().apply { offer(first, loading = true) }
        launch { delay(200); sources.offer(first, second, loading = true) }
        val prepared = prepareNextEpisode(sources, playback, 3, 0) { error(it) }
        assertEquals(second, prepared?.stream)
        assertEquals(200L, currentTime)
        assertEquals(0, sources.updates.subscriptionCount.value)
    }

    @Test
    fun fallbackAfterDelayPreservesAttemptsAndCountdown() = runTest {
        val sources = Sources(setOf(first)).apply { offer(first, loading = true) }
        val prepared = prepareNextEpisode(sources, playback, 3, 1) { error(it) }
        assertEquals(second, prepared?.stream)
        assertEquals(1, prepared?.tried?.attempts)
        assertEquals(3_000L, currentTime)
        val ticks = mutableListOf<Int>()
        countDownNextEpisode { ticks += it }
        assertEquals(listOf(3, 2, 1), ticks)
        assertEquals(6_000L, currentTime)
    }

    @Test
    fun exhaustedFallbackReportsOnlyLastFailureAndRefreshes() = runTest {
        val sources = Sources(setOf(first, second)).apply { offer(first, loading = false) }
        val failures = mutableListOf<String>()
        assertNull(prepareNextEpisode(sources, playback, 5, 1) { failures += it })
        assertEquals(listOf("two"), failures)
        assertEquals(listOf(false, true), sources.refreshes)
        assertEquals(0L, currentTime)
    }

    @Test
    fun hardTimeoutEndsAnUnfinishedSearchAndReleasesTheCollector() = runTest {
        val sources = Sources()
        assertNull(prepareNextEpisode(sources, playback, 2, 1) { error(it) })
        assertEquals(122_000L, currentTime)
        assertEquals(0, sources.updates.subscriptionCount.value)
    }
}

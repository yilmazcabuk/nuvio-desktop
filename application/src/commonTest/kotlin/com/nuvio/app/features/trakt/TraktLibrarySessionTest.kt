package com.nuvio.app.features.trakt

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktLibrarySessionTest {
    private val personal = TraktLibraryList("trakt:list:7", "List", false, slug = "7")
    private val movie = LibraryItem(id = "tt42", type = "movie", name = "Movie", savedAtEpochMs = 123L)
    private val show = LibraryItem(id = "tt10", type = "series", name = "Show", savedAtEpochMs = 456L)

    private class Cache : TraktLibraryCache {
        var saved: TraktLibraryState? = null
        override fun load() = saved
        override fun save(state: TraktLibraryState) { saved = state }
        override fun clear() { saved = null }
    }

    private inner class Source : TraktLibrarySource {
        var tabRequests = 0
        var pages = 0
        var blocked: CompletableDeferred<Unit>? = null
        var onChange: suspend (TraktLibraryChange) -> Unit = {}
        var failure: Throwable? = null
        override suspend fun personalLists(): List<TraktLibraryList> {
            tabRequests++
            return listOf(personal)
        }

        override suspend fun page(tab: TraktLibraryList?, movies: Boolean, number: Int): TraktLibraryPage {
            pages++
            if (tab == null) {
                return if (movies) TraktLibraryPage(listOf(movie), 1, 1)
                else TraktLibraryPage(emptyList(), 0, 1)
            }
            blocked?.await()
            failure?.let { throw it }
            if (movies) return TraktLibraryPage(emptyList(), 0, 1)
            // Skipped remote entries still count toward pagination.
            return if (number == 1) TraktLibraryPage(emptyList(), TRAKT_LIBRARY_PAGE_LIMIT, 2)
            else TraktLibraryPage(listOf(show), 1, 2)
        }

        override suspend fun change(item: LibraryItem, change: TraktLibraryChange) = onChange(change)
    }

    private var now = 1_000_000L
    private val cache = Cache()
    private val source = Source()
    private fun TestScope.session() = TraktLibrarySession(
        scope = backgroundScope,
        now = { now },
        cache = cache,
        isAuthenticated = { true },
        authorizedSource = { source },
        watchlistTitle = { "Watchlist" },
        loadError = { it.message.orEmpty() },
        warn = { _, _ -> },
    )

    @Test
    fun publishesWatchlistBeforePersonalPagesAndPersistsOnlyFinalSnapshot() = runTest {
        val session = session()
        val gate = CompletableDeferred<Unit>()
        source.blocked = gate
        val refresh = async { session.refreshNow() }
        testScheduler.runCurrent()
        assertTrue(session.state.value.isLoading)
        assertEquals("tt42", session.state.value.allItems.single().id)
        assertNull(cache.saved)
        val automatic = async { session.ensureFresh() }
        val forced = async { session.refreshNow() }
        testScheduler.runCurrent()
        assertTrue(automatic.isCompleted)
        assertFalse(forced.isCompleted)
        gate.complete(Unit)
        refresh.await()
        forced.await()
        assertEquals(5, source.pages)
        assertEquals(listOf("tt10", "tt42"), session.state.value.allItems.map { it.id })
        assertEquals(session.state.value, cache.saved)
        assertFalse(session.state.value.isLoading)
    }

    @Test
    fun forceAndAutomaticRefreshUseDistinctCacheWindows() = runTest {
        val provider = TraktLibraryProvider(session())
        provider.refresh(TrackingRefreshIntent.INVALIDATED)
        now += 10_000L
        provider.refresh(TrackingRefreshIntent.USER_INITIATED)
        assertEquals(5, source.pages)
        now++
        provider.refresh(TrackingRefreshIntent.AUTOMATIC)
        assertEquals(5, source.pages)
        provider.refresh(TrackingRefreshIntent.USER_INITIATED)
        assertEquals(10, source.pages)
        assertEquals(1, source.tabRequests)
        now += 60_001L
        provider.refresh(TrackingRefreshIntent.AUTOMATIC)
        assertEquals(15, source.pages)
        assertEquals(2, source.tabRequests)
        assertTrue(provider.contains("tt42", "film"))
        assertEquals(2, provider.snapshot().sections.size)
    }

    @Test
    fun failedMembershipChangeRestoresSnapshotIncludingOnCancellation() = runTest {
        val session = session()
        session.refreshNow()
        val before = session.state.value
        val changes = mutableListOf<TraktLibraryChange>()
        source.onChange = { change ->
            changes += change
            assertEquals(true, session.state.value.membershipFor(movie)[personal.key])
            if (change.add) throw CancellationException("stop")
        }
        assertFailsWith<CancellationException> {
            session.applyMembershipChanges(movie, mapOf(personal.key to true))
        }
        assertEquals(listOf(TraktLibraryChange(null, false), TraktLibraryChange("7", true)), changes)
        assertEquals(before, session.state.value)
    }

    @Test
    fun staleWriteFailureDoesNotRestorePreviousProfile() = runTest {
        val session = session()
        session.refreshNow()
        source.onChange = {
            session.clearLocalState()
            error("write failed")
        }
        assertFailsWith<IllegalStateException> {
            session.applyMembershipChanges(movie, emptyMap())
        }
        assertEquals(TraktLibraryState(), session.state.value)
        assertNull(cache.saved)
    }

    @Test
    fun failedPageDoesNotPersistPartialMembershipAndNextAutomaticAttemptRetries() = runTest {
        val session = session()
        source.failure = IllegalStateException("page failed")
        session.refreshNow()
        assertEquals("page failed", session.state.value.errorMessage)
        assertNull(cache.saved)
        source.failure = null
        session.ensureFresh()
        assertNull(session.state.value.errorMessage)
        assertEquals(session.state.value, cache.saved)
        val restored = this.session()
        restored.ensureLoaded()
        assertEquals(session.state.value, restored.state.value)
    }
}

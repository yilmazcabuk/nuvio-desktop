package com.nuvio.app.core.sync

import com.nuvio.app.features.library.LibrarySourceMode
import com.nuvio.app.features.tracking.WatchProgressSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleProfileSyncTest {
    @Test
    fun coalescesForegroundRequestsAndHonorsCurrentProfileAndSource() = runTest {
        val calls = mutableListOf<String>()
        var active = 1
        val schedule = ScheduleProfileSync(
            profileSyncOperations = ProfileSyncOperations(
                pullAddons = {}, pullPlugins = {}, pullProfileSettings = {},
                syncProviderCredentials = {}, pullLibrary = {}, refreshActiveWatchSource = {},
                pullCollections = {}, pullHomeCatalogSettings = {},
            ),
            profileActivitySyncOperations = ProfileActivitySyncOperations(
                pullLibrary = { calls += "library $it" },
                pullWatchActivity = { calls += "watch $it" },
            ),
            authenticated = { true },
            activeProfileId = { active },
            sources = { ProfileSyncSources(LibrarySourceMode.SIMKL, WatchProgressSource.NUVIO_SYNC) },
            isProviderAuthenticated = { true },
            pluginsEnabled = { true },
            pauseTransitions = {},
            resumeTransitions = {},
            nowEpochMs = { testScheduler.currentTime },
            dispatcher = StandardTestDispatcher(testScheduler),
            accountScopeLock = TransitionTestLock,
            pullStateLock = TransitionTestLock,
            onFailure = { _, _, error -> throw error },
        )
        schedule.requestForegroundPull(1)
        schedule.requestForegroundPull(1)
        advanceTimeBy(2_501)
        assertEquals(listOf("library 1", "watch 1"), calls)
        schedule.requestForegroundPull(1)
        schedule.requestForegroundPull(2)
        advanceTimeBy(2_501)
        assertEquals(2, calls.size)
        active = 2
        schedule.startPeriodicNuvioSyncPull(2)
        advanceTimeBy(15 * 60_000L)
        runCurrent()
        assertEquals(listOf("library 1", "watch 1", "watch 2"), calls)
        schedule.cancelAccountSync()
        advanceTimeBy(15 * 60_000L + 1)
        assertEquals(3, calls.size)
    }
}

package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileSlot
import com.nuvio.app.features.profiles.toSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

class ProfileSessionTest {
    private class Directory(worker: CoroutineDispatcher) : ProfileCache, RemoteProfileDirectory {
        val one = NuvioProfile(profileIndex = 1)
        val two = NuvioProfile(profileIndex = 2)
        var auth: AuthState = AuthState.Authenticated("owner", null, false)
        var stored: ProfileSnapshot? = ProfileSnapshot("owner", 4, false, true, listOf(two, one))
        var onPull: () -> Unit = {}
        val events = mutableListOf<String>()
        var cacheReads = 0
        override fun load(): ProfileSnapshot? {
            cacheReads++
            return stored
        }
        override fun save(snapshot: ProfileSnapshot) {
            events += "save"
            stored = snapshot
        }
        override suspend fun load(userId: String?): List<NuvioProfile> {
            events += "pull"
            onPull()
            return listOf(two, one)
        }
        override suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int) { events += "push" }
        override suspend fun delete(profileIndex: Int) = error("unexpected request")
        val session = ProfileSession(
            account = { auth },
            worker = worker,
            cache = this,
            remote = this,
            onThemeChanged = {},
            onPosterChanged = { events += "poster" },
            onProfileChanged = { events += "notify" },
            preloaders = { emptyList() },
            syncPinCache = {},
            removePin = { events += "pin" },
            clearProfileServices = { events += "services" },
            signOutIfInvalid = { _, _ -> false },
            report = { error, _ -> throw error },
        )
    }

    @Test
    fun authenticatedEntryReusesTheBootstrapSnapshotOnlyForTheSameAccount() = runTest {
        val dir = Directory(StandardTestDispatcher(testScheduler))
        assertTrue(dir.session.loadCachedProfiles())
        dir.session.ensureLoaded("owner")
        assertEquals(1, dir.cacheReads)
        assertEquals(dir.one, dir.session.state.value.activeProfile)
        dir.session.ensureLoaded("other")
        assertEquals(2, dir.cacheReads)
        assertTrue(dir.session.state.value.profiles.isEmpty())
        assertNull(dir.session.state.value.activeProfile)
    }

    @Test
    fun cachesAreScopedToTheirOwnerAndMissingActiveProfileFallsBackToFirstByIndex() = runTest {
        val dir = Directory(StandardTestDispatcher(testScheduler))
        dir.session.ensureLoaded("other")
        assertFalse(dir.session.state.value.isLoaded)
        dir.session.ensureLoaded("owner")
        assertEquals(dir.one, dir.session.state.value.activeProfile)
        dir.session.switchToProfile(2)
        assertEquals(listOf("poster", "save", "notify"), dir.events)
        assertEquals(2, dir.stored?.activeProfileIndex)
        assertTrue(dir.stored!!.hasEverSelectedProfile)
    }

    @Test
    fun stalePullCannotPublishOrOverwriteCacheAfterSignOut() = runTest {
        val dir = Directory(StandardTestDispatcher(testScheduler))
        dir.onPull = { dir.auth = AuthState.Unauthenticated }
        assertNull(dir.session.pullProfiles())
        assertFalse(dir.session.state.value.isLoaded)
        assertEquals(listOf("pull"), dir.events)
    }

    @Test
    fun guestMutationsRemainLocalAndDeleteReselectsTheFirstProfile() = runTest {
        val dir = Directory(StandardTestDispatcher(testScheduler))
        dir.auth = AuthState.Authenticated("guest", null, true)
        assertTrue(dir.session.save(listOf(dir.two.toSlot(), dir.one.toSlot()), 2))
        dir.session.deleteProfile(1)
        assertEquals(listOf("save", "pin", "services", "save"), dir.events)
        assertEquals(2, dir.session.activeProfileId)
        assertEquals("guest", dir.session.state.value.activeProfile?.userId)
    }
}

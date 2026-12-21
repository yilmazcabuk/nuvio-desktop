package com.nuvio.app.features.profiles

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileStartupTest {
    private val unlocked = StartupProfile(2, false)
    private val locked = StartupProfile(3, true)

    @Test
    fun startupRoutesOnlyTheRememberedActiveProfile() {
        val profiles = listOf(unlocked, locked)
        assertEquals(ProfileStartup.Pick, profileStartup(profiles, false, true, 3))
        assertEquals(ProfileStartup.Pick, profileStartup(profiles, true, false, 3))
        assertEquals(ProfileStartup.Enter(2), profileStartup(profiles, true, true, 2))
        assertEquals(ProfileStartup.Unlock(3), profileStartup(profiles, true, true, 3))
        assertEquals(ProfileStartup.Pick, profileStartup(profiles, true, true, 4))
        assertEquals(ProfileStartup.Pick, profileStartup(listOf(locked), true, true, 2))
    }

    @Test
    fun aSingleProfileCanOnlyBypassThePickerWithoutAPin() {
        assertEquals(ProfileStartup.Pick, profileStartup(emptyList(), false, false, 1))
        assertEquals(ProfileStartup.Pick, profileStartup(listOf(locked), false, false, 1))
        assertEquals(ProfileStartup.Enter(2), profileStartup(listOf(unlocked), false, false, 1))
    }

    @Test
    fun onlineSignInTakesPrecedenceOverCachedProfilesOnceVisible() {
        val auth = AuthState.Unauthenticated
        assertEquals(ProfileAccess.SignIn, profileAccess(auth, NetworkCondition.Online, true, true))
        assertEquals(ProfileAccess.Cached, profileAccess(auth, NetworkCondition.Online, true, false))
        assertEquals(ProfileAccess.Cached, profileAccess(auth, NetworkCondition.NoInternet, true, true))
        assertEquals(ProfileAccess.Loading, profileAccess(AuthState.Loading, NetworkCondition.Online, false, false))
    }
}

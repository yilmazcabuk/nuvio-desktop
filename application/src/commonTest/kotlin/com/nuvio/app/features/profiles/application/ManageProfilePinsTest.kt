package com.nuvio.app.features.profiles.application

import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.PinVerifyResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ManageProfilePinsTest {
    private class Pins : ProfilePinService, ProfilePinStore {
        var saved: RememberedPin? = null
        var version = "old"
        var rejected = false
        var signedIn = true
        override suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult = error("remote failed")
        override suspend fun setPin(profileIndex: Int, pin: String, currentPin: String?) = Unit
        override suspend fun clearPin(profileIndex: Int, currentPin: String?) = Unit
        override suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) = Unit
        override fun isRejection(error: Throwable) = rejected
        override fun remember(profileIndex: Int, pin: String, updatedAt: String) {
            saved = RememberedPin(updatedAt) { it == pin }
        }
        override fun read(profileIndex: Int, discardMalformed: Boolean) = saved
        override fun remove(profileIndex: Int) { saved = null }
        val pins = ManageProfilePins(
            authenticated = { signedIn },
            remote = this,
            cache = this,
            refresh = { version = "new" },
            profile = { NuvioProfile(pinEnabled = true, updatedAt = version) },
            text = { it.name },
            report = { _, _ -> },
        )
    }

    @Test
    fun usesCurrentProfileVersionAfterRefreshAndDoesNotFallBackOnServerRejection() = runTest {
        val store = Pins()
        assertTrue(store.pins.setPin(1, "1111").unlocked)
        assertEquals("new", store.saved?.profileUpdatedAt)
        assertTrue(store.pins.verifyPin(1, "1111").unlocked)
        store.rejected = true
        assertFalse(store.pins.verifyPin(1, "1111").unlocked)
    }

    @Test
    fun staleLocalEntryIsDiscardedBeforeMatching() = runTest {
        val store = Pins()
        store.remember(1, "1111", "different")
        store.signedIn = false
        assertEquals(PinVerifyResult(message = "Stale"), store.pins.verifyPin(1, "1111"))
        assertNull(store.saved)
        assertEquals(PinVerifyResult(message = "Missing"), store.pins.verifyPin(1, "1111"))
    }
}

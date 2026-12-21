package com.nuvio.app.features.addons

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManageAddonsTest {
    @Test
    fun deduplicatesRestoredUrlsAndFetchesOnlyEnabledMissingManifests() = runTest {
        val state = MutableStateFlow(AddonCatalogState())
        val calls = mutableListOf<String>()
        val manager = ManageAddons(
            this, state, { true },
            load = { url, _ ->
                calls += url
                AddonManifest(url, url, "", "1", resources = emptyList(), types = emptyList(), transportUrl = url)
            },
            unavailable = { "failed" }, persist = { calls += "save" }, push = { calls += "push" },
        )
        manager.restore(listOf(
            AddonSubscription("first", enabled = false),
            AddonSubscription("first", enabled = true),
            AddonSubscription("second"),
        ), save = true)
        manager.refreshAddon("second")
        advanceUntilIdle()
        assertEquals(listOf("save", "second"), calls)
        assertFalse(state.value.addons.first().enabled)
        assertTrue(state.value.addons.last().isActive)
        manager.setAddonEnabled("first", true)
        advanceUntilIdle()
        assertTrue(state.value.addons.first().isActive)
        assertEquals(listOf("save", "push", "first"), calls.takeLast(3))
    }

    @Test
    fun debouncesPerProfileAndRechecksSessionBeforeSaving() = runTest {
        var signedIn = true
        val calls = mutableListOf<String>()
        val pushes = PushAddons(
            this, { signedIn },
            save = { id, addons -> calls += id.toString() + addons.single().manifestUrl },
            failed = { throw it },
        )
        pushes.schedule(1, listOf(ManagedAddon("old")))
        pushes.schedule(2, listOf(ManagedAddon("second")))
        pushes.schedule(1, listOf(ManagedAddon("new")))
        advanceUntilIdle()
        assertEquals(setOf("1new", "2second"), calls.toSet())
        pushes.schedule(2, listOf(ManagedAddon("ignored")))
        signedIn = false
        advanceUntilIdle()
        assertEquals(2, calls.size)
    }
}

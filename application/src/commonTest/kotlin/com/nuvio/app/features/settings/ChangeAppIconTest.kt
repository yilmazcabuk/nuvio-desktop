package com.nuvio.app.features.settings

import com.nuvio.app.features.membership.CosmeticEntitlement
import com.nuvio.app.features.membership.CosmeticEntitlements
import com.nuvio.app.features.membership.MemberAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChangeAppIconTest {
    @Test
    fun anUnsuccessfulChangeKeepsTheSelectedIcon() = runTest {
        val saved = mutableListOf<String>()
        val icons = ChangeAppIcon(activate = { false }, save = { saved += it })
        icons.restore(null) { "AppIconGold" }
        icons.select(AppIconOption.ORIGINAL)
        assertEquals(listOf("gold"), saved)
        assertEquals(AppIconOption.GOLD, icons.state.value.selected)
        assertTrue(icons.state.value.changeFailed)
        icons.clearFailure()
        assertFalse(icons.state.value.changeFailed)
    }

    @Test
    fun aCancelledPlatformRequestClearsPendingState() = runTest {
        val icons = ChangeAppIcon(activate = { throw CancellationException() }, save = { error("unexpected") })
        assertFailsWith<CancellationException> { icons.select(AppIconOption.GOLD) }
        assertEquals(AppIconSettingsState(), icons.state.value)
    }

    @Test
    fun accessRevokedDuringActivationRevertsTheCompletedSelection() = runTest {
        val allowed = MemberAccess(entitlements = CosmeticEntitlements(setOf(CosmeticEntitlement.GOLD_THEME)))
        val access = MutableStateFlow<MemberAccess?>(allowed)
        val saved = mutableListOf<String>()
        val activation = CompletableDeferred<Boolean>()
        val icons = ChangeAppIcon(
            activate = { if (it == AppIconOption.GOLD.platformName) activation.await() else true },
            save = { saved += it },
        )
        val observer = launch { icons.observeAccess(access) { saved += "safe" } }
        launch { icons.select(AppIconOption.GOLD) }
        testScheduler.runCurrent()
        assertEquals(AppIconOption.GOLD, icons.state.value.pending)
        access.value = MemberAccess.None
        testScheduler.runCurrent()
        assertTrue(saved.isEmpty())
        activation.complete(true)
        testScheduler.runCurrent()
        assertEquals(listOf("gold", "safe", "original"), saved)
        assertEquals(AppIconSettingsState(), icons.state.value)
        observer.cancel()
    }

    @Test
    fun aFailedAutomaticReversionDoesNotRequestAnotherActivation() = runTest {
        val access = MutableStateFlow<MemberAccess?>(MemberAccess.None)
        var attempts = 0
        val icons = ChangeAppIcon(activate = { ++attempts > 1 }, save = {})
        icons.restore("gold") { null }
        val observer = launch { icons.observeAccess(access) {} }
        testScheduler.runCurrent()
        assertEquals(1, attempts)
        assertTrue(icons.state.value.changeFailed)
        assertEquals(AppIconOption.GOLD, icons.state.value.selected)
        observer.cancel()
    }

    @Test
    fun reversionWaitsForVerifiedAccessAndForThePlatform() = runTest {
        val access = MutableStateFlow<MemberAccess?>(null)
        val calls = mutableListOf<String>()
        val icons = ChangeAppIcon(activate = { true }, save = { calls += it })
        icons.restore("gold") { error("should use saved choice") }
        val observer = launch { icons.observeAccess(access) { calls += "safe" } }
        testScheduler.runCurrent()
        assertTrue(calls.isEmpty())
        access.value = MemberAccess.None
        testScheduler.runCurrent()
        assertEquals(listOf("safe", "original"), calls)
        observer.cancel()
    }
}

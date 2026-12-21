package com.nuvio.app.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LinkDeviceTest {
    private var requests = 0
    private var polls = 0
    private var completions = 0
    private var current = true
    private val failures = mutableListOf<Throwable>()

    private fun CoroutineScope.link(poll: () -> DeviceLinkStatus) = LinkDevice(
        scope = this,
        request = {
            requests++
            DeviceChallenge(
                code = "ABCD-1234",
                verificationUrl = null,
                pollIntervalSeconds = 1,
                isCurrent = { current },
                poll = {
                    polls++
                    poll()
                },
                complete = { completions++ },
            )
        },
        onFailure = { failures += it },
    )

    @Test
    fun duplicateStartsAndIntermittentErrorsKeepOneChallenge() = runTest {
        val device = link {
            when (polls) {
                1, 2, 4 -> error("offline")
                3 -> DeviceLinkStatus.Pending
                else -> DeviceLinkStatus.Approved
            }
        }
        device.start()
        device.start()
        testScheduler.advanceUntilIdle()
        assertEquals(1, requests)
        assertEquals(1, completions)
        assertEquals(10_000L, testScheduler.currentTime)
        assertEquals(DeviceLinkAuthState.Waiting("ABCD-1234", null, true), device.state.value)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun timeoutStopsPollingWithoutExchangingCredentials() = runTest {
        val device = link { DeviceLinkStatus.Pending }
        device.start()
        testScheduler.advanceUntilIdle()
        assertEquals(120, polls)
        assertEquals(0, completions)
        assertEquals(DeviceLinkAuthState.Failed(DeviceLinkAuthFailure.Expired), device.state.value)
    }

    @Test
    fun serverChangeDuringApprovalInvalidatesTheChallenge() = runTest {
        val device = link {
            current = false
            DeviceLinkStatus.Approved
        }
        device.start()
        testScheduler.advanceUntilIdle()
        assertEquals(0, completions)
        assertEquals(DeviceLinkAuthState.Idle, device.state.value)
    }

    @Test
    fun cancellationStopsAnOutstandingChallenge() = runTest {
        val device = link { DeviceLinkStatus.Pending }
        device.start()
        testScheduler.runCurrent()
        device.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(0, polls)
        assertEquals(DeviceLinkAuthState.Idle, device.state.value)
    }
}

package com.nuvio.app.features.usenet

import kotlinx.coroutines.test.runTest
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveUsenetFallbackTest {
    private val server = mapOf("first" to "A", "second" to "A", "third" to "B", "last" to "C")

    @Test
    fun providerFailuresSkipOnlyReleasesOnThatServer() = runTest {
        val session = session()
        assertFailsWith<UsenetPlaybackException> {
            session.prepareCandidate("first") {
                throw UsenetPlaybackException("quota", scope = UsenetFailureScope.PROVIDER)
            }
        }
        assertEquals("third", session.next())
        assertEquals(1, session.attempts)
    }

    @Test
    fun exhaustsTheAggregateBudgetAcrossTheSelectedAndReplacementReleases() = runTest {
        var now = 0L
        val session = session { now }
        session.prepareCandidate("first") { now += 60_000 }
        session.prepareCandidate(checkNotNull(session.next())) { now += 30_000 }
        session.prepareCandidate(checkNotNull(session.next())) { now += 30_000 }
        assertTrue(session.budgetExhausted)
        assertNull(session.next())
    }

    private fun session(clock: () -> Long = { 0L }) = ResolveUsenetFallback(
        selected = "first",
        orderedStreams = server.keys.toList(),
        describe = { release ->
            val key = FallbackKey(release, servers = listOf(server.getValue(release)))
            FallbackRelease(key, isUsenet = true)
        },
        nowMs = clock,
        isEnabled = { true },
        messages = UsenetFallbackMessages("budget", "timeout", "failed", "too slow", emptyMap()),
    )
}

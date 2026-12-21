package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class UsenetPreparationTest {
    @Test fun failuresPreserveTheirScopeAndKind() = runTest {
        for (scope in UsenetPreparationException.Scope.entries) {
            val failure = assertFailsWith<UsenetPlaybackException> {
                prepareUsenetPlayback<Unit> { throw UsenetPreparationException("unavailable", scope, "kind") }
            }
            assertEquals(scope.name, failure.scope.name)
            assertEquals("kind", failure.failure)
            assertEquals("unavailable", failure.message)
        }
    }

    @Test fun cancellationIsNeverReportedAsAPlaybackFailure() = runTest {
        val cancellation = CancellationException("stopped")
        assertSame(cancellation, assertFailsWith<CancellationException> {
            prepareUsenetPlayback<Unit> { throw cancellation }
        })
    }
}

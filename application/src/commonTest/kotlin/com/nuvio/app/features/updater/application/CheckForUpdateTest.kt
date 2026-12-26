package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.AppUpdateAssetCandidate
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector
import com.nuvio.app.features.updater.domain.UpdateChannel
import com.nuvio.app.features.updater.domain.UpdateRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CheckForUpdateTest {
    private val selector = AppUpdateAssetSelector(fileExtensions = listOf(".msi"))

    @Test
    fun ignoredUpdateRemainsAvailableAndOnlyPromptsWhenForced() = runTest {
        val check = checker { listOf(release("1.2.0")) }

        val automatic = assertIs<UpdateCheck.Available>(check(UpdateChannel.STABLE, "1.2.0", force = false))
        assertFalse(automatic.shouldNotify)
        assertEquals("1.2.0", automatic.update.tag)
        val manual = assertIs<UpdateCheck.Available>(check(UpdateChannel.STABLE, "1.2.0", force = true))
        assertTrue(manual.shouldNotify)
        assertEquals(automatic.update, manual.update)
    }

    @Test
    fun switchingFromPrereleaseToStableDoesNotOfferADowngrade() = runTest {
        val check = checker(installedVersion = "1.2.0-beta.1") { listOf(release("1.1.0")) }
        assertEquals(
            UpdateCheck.UpToDate(waitingForStable = true),
            check(UpdateChannel.STABLE, ignoredTag = null, force = true),
        )
    }

    @Test
    fun desktopChecksOnlyFirstPublishedReleaseWhileBetaCanUseNextCompatibleInstaller() = runTest {
        val check = checker {
            listOf(release("2.0.0").copy(draft = true), release("1.9.0", "app.zip"), release("1.8.0"))
        }
        assertEquals(
            UpdateCheck.UpToDate(waitingForStable = false),
            check(UpdateChannel.ALL_RELEASES, ignoredTag = null, force = false),
        )
        val beta = assertIs<UpdateCheck.Available>(check(UpdateChannel.BETA, ignoredTag = null, force = false))
        assertEquals("1.8.0", beta.update.tag)
    }

    @Test
    fun missingReleaseAndSourceFailureHaveDifferentOutcomes() = runTest {
        val empty = checker { emptyList() }
        assertIs<UpdateCheck.UpToDate>(empty(UpdateChannel.BETA, ignoredTag = null, force = true))

        val failure = IllegalStateException("offline")
        val unavailable = checker { throw failure }
        assertEquals(UpdateCheck.Failed(failure), unavailable(UpdateChannel.BETA, ignoredTag = null, force = true))
    }

    @Test
    fun cancellationIsPropagatedInsteadOfReportedAsFailure() = runTest {
        val check = checker { throw CancellationException("channel changed") }
        assertFailsWith<CancellationException> { check(UpdateChannel.STABLE, ignoredTag = null, force = false) }
    }

    private fun checker(installedVersion: String = "1.0.0", source: UpdateReleaseSource) =
        CheckForUpdate(source, selector, installedVersion)

    private fun release(tag: String, file: String = "app.msi") = UpdateRelease(
        tagName = tag,
        assets = listOf(AppUpdateAssetCandidate(file, "https://example.test/$file")),
    )
}

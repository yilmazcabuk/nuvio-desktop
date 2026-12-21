package com.nuvio.app.features.library

import com.nuvio.app.features.tracking.TrackingLibraryProvider
import com.nuvio.app.features.tracking.TrackingLibrarySnapshot
import com.nuvio.app.features.tracking.TrackingLibraryTab
import com.nuvio.app.features.tracking.TrackingLibraryTabKind
import com.nuvio.app.features.tracking.TrackingMembershipRemovalConfirmation
import com.nuvio.app.features.tracking.TrackingMembershipRemovalImpact
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditLibraryMembershipTest {
    private val writes = mutableListOf<String>()
    private val provider = object : TrackingLibraryProvider {
        override val providerId = TrackingProviderId.TRAKT
        override val changes = emptyFlow<Unit>()
        override val connectionRefreshIntent = TrackingRefreshIntent.AUTOMATIC
        override fun ensureLoaded() = Unit
        override suspend fun refresh(intent: TrackingRefreshIntent) = Unit
        override fun contains(contentId: String, contentType: String?) = true
        override fun find(contentId: String): LibraryItem? = null
        override fun snapshot() = TrackingLibrarySnapshot(
            tabs = listOf(TrackingLibraryTab("history", "History", providerId, TrackingLibraryTabKind.STATUS)),
        )
        override suspend fun membership(item: LibraryItem) = mapOf("history" to true)
        override fun toggledDefaultMembership(currentMembership: Map<String, Boolean>) = mapOf("history" to false)
        override fun membershipRemovalConfirmation(item: LibraryItem, desiredMembership: Map<String, Boolean>) =
            TrackingMembershipRemovalConfirmation(providerId, setOf(TrackingMembershipRemovalImpact.WATCHED_HISTORY))

        override suspend fun applyMembership(
            profileId: Int,
            item: LibraryItem,
            desiredMembership: Map<String, Boolean>,
            destructiveRemovalConfirmed: Boolean,
        ): Nothing? {
            assertEquals(mapOf("history" to false), desiredMembership)
            assertTrue(destructiveRemovalConfirmed)
            writes += "provider $profileId"
            return null
        }
    }

    @Test
    fun confirmationHappensBeforeAnyLocalOrRemoteChanges() = runTest {
        val edits = EditLibraryMembership(
            providers = { listOf(provider) },
            selectedProvider = { provider },
            currentProfile = { 7 },
            contains = { false },
            save = { writes += "save" },
            remove = { error("unexpected removal") },
            toggleLocal = { error("unexpected toggle") },
            publish = { writes += "publish" },
            unsupportedTitle = { "Unsupported" },
            reportFailure = { _, error -> throw error },
        )
        val item = LibraryItem("tt1", "movie", "Film", savedAtEpochMs = 0)
        val desired = mapOf(LOCAL_LIBRARY_LIST_KEY to true, "history" to false)
        val pending = edits.applyMembershipChanges(item, desired, emptySet())
        assertTrue(pending.requiresRemovalConfirmation)
        assertTrue(writes.isEmpty())
        edits.applyMembershipChanges(item, desired, setOf(provider.providerId))
        assertEquals(listOf("save", "provider 7", "publish"), writes)
    }
}

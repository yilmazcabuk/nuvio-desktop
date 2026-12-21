package com.nuvio.app.features.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class LoadCommunityTest {
    @Test
    fun completedSectionsAreReusedAndFailedDonationLookupDoesNotDiscardMembers() = runTest {
        var calls = 0
        val member = communitySupporter("Alex", null, null, null)!!
        val loader = LoadCommunity(
            contributors = {
                calls++
                listOf("B", "A", "Z").map { CommunityContributor(it, null, null, if (it == "Z") 3 else 1) }
            },
            supporters = { listOf(member, member) },
            progress = { error("offline") },
        )
        loader.loadContributors()
        loader.loadContributors()
        assertEquals(1, calls)
        assertEquals(listOf("Z", "A", "B"), loader.contributorsState.value.data?.map { it.login })
        loader.loadContributors(force = true)
        assertEquals(2, calls)
        loader.loadSupporters()
        val wall = loader.supportersState.value.data
        assertEquals(listOf("alex-#0", "alex-#1"), wall?.supporters?.map { it.key })
        assertNull(wall?.progress)
    }

    @Test
    fun cancellationResetsLoadingAndTheOtherSectionCanBeRetried() = runTest {
        var offline = true
        val loader = LoadCommunity(
            contributors = { throw CancellationException() },
            supporters = {
                if (offline) throw CommunityRequestException(CommunityError.RequestFailed)
                emptyList()
            },
            progress = { null },
        )
        assertFailsWith<CancellationException> { loader.loadContributors() }
        assertFalse(loader.contributorsState.value.loading)
        loader.loadSupporters()
        assertEquals(CommunityError.RequestFailed, loader.supportersState.value.error)
        offline = false
        loader.loadSupporters()
        assertNull(loader.supportersState.value.error)
    }
}

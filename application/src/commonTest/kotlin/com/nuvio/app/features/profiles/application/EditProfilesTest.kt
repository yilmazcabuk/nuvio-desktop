package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.features.profiles.MAX_PROFILES
import com.nuvio.app.features.profiles.ProfileCreationResult
import com.nuvio.app.features.profiles.ProfileFields
import com.nuvio.app.features.profiles.ProfileSlot
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditProfilesTest {
    private val fields = ProfileFields("Original", "#040404", avatarId = "sky")
    private var owner: AuthState = AuthState.Authenticated("A", "a@example.test", false)
    private var slots = listOf(ProfileSlot(1, fields, usesPrimaryPlugins = true), ProfileSlot(3, fields))
    private var refreshed = false
    private var writes = emptyList<Int>()
    private var afterRefresh: () -> Unit = {}
    private var duringSave: () -> Unit = {}

    private val editor = EditProfiles(
        account = { owner },
        directory = object : ProfileDirectory {
            override fun current() = slots
            override suspend fun refresh(): List<ProfileSlot> {
                refreshed = true
                afterRefresh()
                return slots
            }
            override suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int): Boolean {
                duringSave()
                slots = profiles
                writes = writes + changedIndex
                return true
            }
        },
    )

    @Test
    fun signedInCreationRefreshesFirstAndFillsTheLowestGap() = runTest {
        assertEquals(ProfileCreationResult.Created, editor.create(fields))
        assertTrue(refreshed)
        assertEquals(listOf(2), writes)
        assertEquals(listOf(1, 3, 2), slots.map { it.index })
    }

    @Test
    fun anonymousAccountsUseLocalSlotsAndRespectTheLimit() = runTest {
        owner = AuthState.Authenticated("guest", null, true)
        slots = (1..MAX_PROFILES).map { ProfileSlot(it, fields) }
        assertEquals(ProfileCreationResult.LimitReached, editor.create(fields))
        assertTrue(!refreshed && writes.isEmpty())
    }

    @Test
    fun switchingAccountsDuringRefreshPreventsTheWrite() = runTest {
        afterRefresh = { owner = AuthState.Unauthenticated }
        assertEquals(ProfileCreationResult.SignInRequired, editor.create(fields))
        assertTrue(writes.isEmpty())
    }

    @Test
    fun switchingAccountsDuringSaveDoesNotReportSuccessToAnotherUser() = runTest {
        duringSave = { owner = AuthState.Authenticated("B", null, false) }
        assertEquals(ProfileCreationResult.SignInRequired, editor.create(fields))
    }

    @Test
    fun editingOneSlotPreservesThePluginChoiceAndOtherProfiles() = runTest {
        val updated = fields.copy(name = "Changed", profileBackgroundId = "forest")
        editor.update(1, updated)
        assertEquals(listOf(ProfileSlot(1, updated, true), ProfileSlot(3, fields)), slots)
        assertEquals(listOf(1), writes)
    }
}

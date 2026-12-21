package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.features.profiles.ProfileCreationResult
import com.nuvio.app.features.profiles.ProfileFields
import com.nuvio.app.features.profiles.ProfileSlot
import com.nuvio.app.features.profiles.nextProfileIndex
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface ProfileDirectory {
    fun current(): List<ProfileSlot>
    suspend fun refresh(): List<ProfileSlot>?
    suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int): Boolean
}

class EditProfiles(
    private val directory: ProfileDirectory,
    private val account: () -> AuthState,
) {
    private val creation = Mutex()

    suspend fun create(fields: ProfileFields): ProfileCreationResult = creation.withLock {
        val owner = account() as? AuthState.Authenticated
            ?: return@withLock ProfileCreationResult.SignInRequired
        val existing = if (owner.isAnonymous) directory.current() else directory.refresh()
        if (account() != owner) return@withLock ProfileCreationResult.SignInRequired
        if (existing == null) return@withLock ProfileCreationResult.Failed
        val index = nextProfileIndex(existing) ?: return@withLock ProfileCreationResult.LimitReached
        val saved = directory.save(existing + ProfileSlot(index, fields), index)
        when {
            account() != owner -> ProfileCreationResult.SignInRequired
            saved -> ProfileCreationResult.Created
            else -> ProfileCreationResult.Failed
        }
    }

    suspend fun update(index: Int, fields: ProfileFields) {
        val profiles = directory.current().map { if (it.index == index) it.copy(fields = fields) else it }
        directory.save(profiles, index)
    }
}

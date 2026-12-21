package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.isAnonymous
import com.nuvio.app.core.auth.userId
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileSlot
import com.nuvio.app.features.profiles.ProfileState
import com.nuvio.app.features.profiles.toLocalProfile
import com.nuvio.app.features.profiles.toSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ProfileSnapshot(
    val userId: String,
    val activeProfileIndex: Int,
    val hasEverSelectedProfile: Boolean,
    val rememberLastProfileEnabled: Boolean,
    val profiles: List<NuvioProfile>,
)

interface ProfileCache {
    fun load(): ProfileSnapshot?
    fun save(snapshot: ProfileSnapshot)
}

interface RemoteProfileDirectory {
    suspend fun load(userId: String?): List<NuvioProfile>?
    suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int)
    /** True when a local PIN must be removed along with the remote profile. */
    suspend fun delete(profileIndex: Int): Boolean
}

class ProfileSession(
    private val account: () -> AuthState,
    private val worker: CoroutineDispatcher,
    private val cache: ProfileCache,
    private val remote: RemoteProfileDirectory,
    private val onThemeChanged: () -> Unit,
    private val onPosterChanged: () -> Unit,
    private val onProfileChanged: (Int) -> Unit,
    private val preloaders: () -> List<suspend (Int) -> Unit>,
    private val syncPinCache: (List<NuvioProfile>) -> Unit,
    private val removePin: (Int) -> Unit,
    private val clearProfileServices: (Int) -> Unit,
    private val signOutIfInvalid: suspend (Throwable, String) -> Boolean,
    private val report: (Throwable, String) -> Unit,
) : ProfileDirectory {
    private val profileSwitchMutex = Mutex()
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    private var activeProfileIndex: Int = 1
    private var loadedCacheForUserId: String? = null

    val activeProfileId: Int get() = activeProfileIndex

    fun setRememberLastProfileEnabled(enabled: Boolean) {
        if (_state.value.rememberLastProfileEnabled == enabled) return

        _state.value = _state.value.copy(rememberLastProfileEnabled = enabled)
        persist()
    }

    fun loadCachedProfiles(): Boolean {
        val stored = cache.load() ?: return false
        loadedCacheForUserId = stored.userId
        applyStoredPayload(stored)
        onThemeChanged()
        return _state.value.profiles.isNotEmpty()
    }

    fun ensureLoaded(userId: String) {
        if (loadedCacheForUserId == userId && _state.value.isLoaded) return

        val stored = cache.load()
        loadedCacheForUserId = userId
        if (stored == null || stored.userId != userId) {
            _state.value = ProfileState()
            activeProfileIndex = 1
            return
        }

        applyStoredPayload(stored)
    }

    fun clearInMemory() {
        loadedCacheForUserId = null
        activeProfileIndex = 1
        _state.value = ProfileState()
    }

    suspend fun pullProfiles(): List<NuvioProfile>? {
        val authState = account()
        if (authState.isAnonymous) {
            if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
            return _state.value.profiles
        }
        return try {
            val profiles = remote.load(authState.userId)?.sortedBy { it.profileIndex } ?: return null
            if (account() != authState) return null
            _state.value = _state.value.copy(
                profiles = profiles,
                isLoaded = true,
                activeProfile = profiles.find { it.profileIndex == activeProfileIndex }
                    ?: profiles.firstOrNull(),
            )
            if (_state.value.activeProfile != null) {
                activeProfileIndex = _state.value.activeProfile!!.profileIndex
            }
            persist()
            profiles
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (account() != authState) return null
            if (signOutIfInvalid(e, "Profile pull")) return null
            report(e, "Failed to pull profiles")
            if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
            null
        }
    }

    suspend fun preload(profileIndex: Int) {
        coroutineScope {
            preloaders().forEach { preload ->
                launch { runCatching { preload(profileIndex) } }
            }
        }
    }

    suspend fun switchToProfile(profileIndex: Int) {
        profileSwitchMutex.withLock {
            withContext(worker) {
                selectProfile(profileIndex)
            }
        }
    }

    private fun selectProfile(profileIndex: Int) {
        activeProfileIndex = profileIndex
        onPosterChanged()
        val selectedProfile = _state.value.profiles.find { it.profileIndex == profileIndex }
        _state.value = _state.value.copy(
            activeProfile = selectedProfile,
            hasEverSelectedProfile = selectedProfile != null || _state.value.hasEverSelectedProfile,
        )
        persist()
        onProfileChanged(profileIndex)
    }

    override fun current() = state.value.profiles.map(NuvioProfile::toSlot)
    override suspend fun refresh() = pullProfiles()?.map(NuvioProfile::toSlot)

    override suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int): Boolean {
        if (account().isAnonymous) {
            applyLocally(profiles)
            return true
        }
        try {
            remote.save(profiles, changedIndex)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!signOutIfInvalid(e, "Profile push")) {
                report(e, "Failed to push profiles")
            }
            return false
        }
        pullProfiles()
        return true
    }

    suspend fun deleteProfile(profileIndex: Int) {
        if (account().isAnonymous) {
            val remaining = _state.value.profiles.filter { it.profileIndex != profileIndex }
            removePin(profileIndex)
            clearProfileServices(profileIndex)
            _state.value = _state.value.copy(
                profiles = remaining,
                activeProfile = if (_state.value.activeProfile?.profileIndex == profileIndex) remaining.firstOrNull() else _state.value.activeProfile,
            )
            if (_state.value.activeProfile != null) {
                activeProfileIndex = _state.value.activeProfile!!.profileIndex
            }
            persist()
            return
        }
        try {
            if (remote.delete(profileIndex)) removePin(profileIndex)
            clearProfileServices(profileIndex)
            pullProfiles()
        } catch (e: Throwable) {
            if (signOutIfInvalid(e, "Profile delete")) return
            report(e, "Failed to delete profile $profileIndex")
        }
    }

    private fun applyLocally(payloads: List<ProfileSlot>) {
        val authState = account() as? AuthState.Authenticated ?: return
        val profiles = payloads.map { it.toLocalProfile(authState.userId) }.sortedBy { it.profileIndex }
        _state.value = _state.value.copy(
            profiles = profiles,
            isLoaded = true,
            activeProfile = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull(),
        )
        if (_state.value.activeProfile != null) {
            activeProfileIndex = _state.value.activeProfile!!.profileIndex
        }
        syncPinCache(profiles)
        persist()
    }

    private fun applyStoredPayload(stored: ProfileSnapshot) {
        val profiles = stored.profiles.sortedBy { it.profileIndex }
        activeProfileIndex = stored.activeProfileIndex
        _state.value = ProfileState(
            profiles = profiles,
            activeProfile = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull(),
            isLoaded = profiles.isNotEmpty(),
            hasEverSelectedProfile = stored.hasEverSelectedProfile,
            rememberLastProfileEnabled = stored.rememberLastProfileEnabled,
        )
        _state.value.activeProfile?.let { activeProfileIndex = it.profileIndex }
        syncPinCache(profiles)
    }

    private fun persist() {
        val owner = account() as? AuthState.Authenticated ?: return
        val state = _state.value
        cache.save(
            ProfileSnapshot(
                userId = owner.userId,
                activeProfileIndex = activeProfileIndex,
                hasEverSelectedProfile = state.hasEverSelectedProfile,
                rememberLastProfileEnabled = state.rememberLastProfileEnabled,
                profiles = state.profiles,
            ),
        )
    }
}

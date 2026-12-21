package com.nuvio.app.features.profiles.application

import com.nuvio.app.features.profiles.MAX_PROFILES
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.PinVerifyResult
import kotlinx.coroutines.CancellationException

interface ProfilePinService {
    suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult
    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String?)
    suspend fun clearPin(profileIndex: Int, currentPin: String?)
    suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String)
    fun isRejection(error: Throwable): Boolean
}

class RememberedPin(val profileUpdatedAt: String, val matches: (String) -> Boolean) {
    fun isStale(profile: NuvioProfile): Boolean =
        profileUpdatedAt.isNotBlank() && profile.updatedAt.isNotBlank() && profileUpdatedAt != profile.updatedAt
}

interface ProfilePinStore {
    fun remember(profileIndex: Int, pin: String, updatedAt: String)
    fun read(profileIndex: Int, discardMalformed: Boolean): RememberedPin?
    fun remove(profileIndex: Int)
}

enum class PinMessage { SetOffline, SetFailed, ClearOffline, ClearFailed, Missing, Stale, Incorrect }

class ManageProfilePins(
    private val authenticated: () -> Boolean,
    private val remote: ProfilePinService,
    private val cache: ProfilePinStore,
    private val refresh: suspend () -> Unit,
    private val profile: (Int) -> NuvioProfile?,
    private val text: suspend (PinMessage) -> String,
    private val report: (Throwable, String) -> Unit,
) {
    suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult {
        if (!authenticated()) {
            return verifyPinLocally(profileIndex, pin)
        }

        return runCatching {
            val result = remote.verifyPin(profileIndex, pin)
            if (result.unlocked) {
                refresh()
                rememberVerifiedPin(profileIndex, pin)
            }
            result
        }.getOrElse { e ->
            if (e is CancellationException) throw e
            if (remote.isRejection(e)) return PinVerifyResult(unlocked = false)
            report(e, "Failed to verify pin")
            verifyPinLocally(profileIndex, pin)
        }
    }

    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String? = null): PinVerifyResult {
        if (!authenticated()) {
            return PinVerifyResult(unlocked = false, message = text(PinMessage.SetOffline))
        }

        return runCatching {
            remote.setPin(profileIndex, pin, currentPin)
            refresh()
            rememberVerifiedPin(profileIndex, pin)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            report(e, "Failed to set pin")
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = text(PinMessage.SetFailed))
        }
    }

    suspend fun clearPin(profileIndex: Int, currentPin: String? = null): PinVerifyResult {
        if (!authenticated()) {
            return PinVerifyResult(unlocked = false, message = text(PinMessage.ClearOffline))
        }

        return runCatching {
            remote.clearPin(profileIndex, currentPin)
            refresh()
            cache.remove(profileIndex)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            report(e, "Failed to clear pin")
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = text(PinMessage.ClearFailed))
        }
    }

    suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) {
        runCatching {
            remote.clearPinWithPassword(profileIndex, accountPassword)
            refresh()
            cache.remove(profileIndex)
        }.onFailure { e ->
            report(e, "Failed to clear pin with password")
        }
    }

    private fun rememberVerifiedPin(profileIndex: Int, pin: String) {
        cache.remember(profileIndex, pin, profile(profileIndex)?.updatedAt.orEmpty())
    }

    private suspend fun verifyPinLocally(profileIndex: Int, pin: String): PinVerifyResult {
        val current = profile(profileIndex)
        if (current?.pinEnabled != true) return PinVerifyResult(unlocked = true)
        val cached = cache.read(profileIndex, discardMalformed = false)
            ?: return PinVerifyResult(message = text(PinMessage.Missing))
        if (cached.isStale(current)) {
            cache.remove(profileIndex)
            return PinVerifyResult(message = text(PinMessage.Stale))
        }
        return if (cached.matches(pin)) {
            PinVerifyResult(unlocked = true)
        } else {
            PinVerifyResult(message = text(PinMessage.Incorrect))
        }
    }

    fun syncPinCache(profiles: List<NuvioProfile>) {
        val profilesByIndex = profiles.associateBy { it.profileIndex }
        for (index in 1..MAX_PROFILES) {
            val profile = profilesByIndex[index]
            if (profile == null || !profile.pinEnabled || cache.read(index, discardMalformed = true)?.isStale(profile) == true) {
                cache.remove(index)
            }
        }
    }
}

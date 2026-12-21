package com.nuvio.app.features.profiles

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition

enum class ProfileAccess { Loading, SignIn, Cached, Authenticated }

fun profileAccess(
    auth: AuthState,
    network: NetworkCondition,
    hasProfiles: Boolean,
    showingSignIn: Boolean,
): ProfileAccess = when (auth) {
    AuthState.Loading -> if (hasProfiles) ProfileAccess.Cached else ProfileAccess.Loading
    AuthState.Unauthenticated ->
        if (hasProfiles && (network != NetworkCondition.Online || !showingSignIn)) {
            ProfileAccess.Cached
        } else {
            ProfileAccess.SignIn
        }
    is AuthState.Authenticated -> ProfileAccess.Authenticated
}

data class StartupProfile(val index: Int, val pinEnabled: Boolean)

sealed interface ProfileStartup {
    data object Pick : ProfileStartup
    data class Enter(val index: Int) : ProfileStartup
    data class Unlock(val index: Int) : ProfileStartup
}

fun profileStartup(
    profiles: List<StartupProfile>,
    rememberLast: Boolean,
    hasSelected: Boolean,
    activeIndex: Int,
): ProfileStartup {
    if (rememberLast && hasSelected) {
        profiles.firstOrNull { it.index == activeIndex }?.let {
            return if (it.pinEnabled) ProfileStartup.Unlock(it.index) else ProfileStartup.Enter(it.index)
        }
    }
    val only = profiles.singleOrNull() ?: return ProfileStartup.Pick
    return if (only.pinEnabled) ProfileStartup.Pick else ProfileStartup.Enter(only.index)
}

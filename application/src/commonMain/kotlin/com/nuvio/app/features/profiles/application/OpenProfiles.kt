package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition
import com.nuvio.app.features.profiles.ProfileAccess
import com.nuvio.app.features.profiles.profileAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

class OpenProfiles(
    private val scope: CoroutineScope,
    private val loadAccount: (String) -> Unit,
    private val clearAccount: () -> Unit,
    private val pullProfiles: suspend () -> Unit,
    private val switch: suspend (Int) -> Unit,
    private val warm: suspend () -> Unit,
    private val sync: suspend (Int) -> Unit,
) {
    private var cachedEntry: Job? = null

    suspend fun reconcile(
        auth: AuthState,
        network: NetworkCondition,
        hasProfiles: Boolean,
        showingSignIn: Boolean,
        enterCached: suspend () -> Unit,
    ): ProfileAccess {
        val access = profileAccess(auth, network, hasProfiles, showingSignIn)
        when (access) {
            ProfileAccess.Loading -> Unit
            ProfileAccess.Cached -> {
                // Keep entry alive across successive network and session updates.
                if (cachedEntry?.isActive != true) cachedEntry = scope.launch { enterCached() }
            }
            ProfileAccess.SignIn -> {
                cachedEntry?.cancelAndJoin()
                cachedEntry = null
                clearAccount()
            }
            ProfileAccess.Authenticated -> {
                loadAccount((auth as AuthState.Authenticated).userId)
                cachedEntry?.join()
            }
        }
        return access
    }

    suspend fun refresh(userId: String) {
        loadAccount(userId)
        pullProfiles()
    }

    suspend fun select(index: Int, syncOnEnter: Boolean) {
        switch(index)
        warm()
        if (syncOnEnter) sync(index)
    }
}

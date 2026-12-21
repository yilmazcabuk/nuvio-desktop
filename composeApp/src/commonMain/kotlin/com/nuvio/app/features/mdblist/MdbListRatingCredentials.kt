package com.nuvio.app.features.mdblist

internal val MdbListSettings.credential: MdbListRatingsCredential?
    get() = apiKey.trim().takeIf { it.isNotEmpty() }?.let { MdbListRatingsCredential.ApiKey(it) }
        ?: accountScope?.let { MdbListRatingsCredential.Account(it) }

internal fun MdbListSettings.withAccount(state: MdbListAuthState, profileId: Int): MdbListSettings = copy(
    accountScope = state.scope.takeIf { state.isAuthenticated && it.profileId == profileId }
)

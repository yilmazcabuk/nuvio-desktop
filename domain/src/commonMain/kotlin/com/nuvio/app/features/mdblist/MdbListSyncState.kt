package com.nuvio.app.features.mdblist

enum class MdbListSyncError { UNAVAILABLE, INVALID_RESPONSE, RATE_LIMIT, AUTHORIZATION_REVOKED }

data class MdbListProgressState(
    val scope: MdbListAuthScope? = null,
    val projection: MdbListProgressProjection = MdbListProgressProjection.Empty
)

data class MdbListSyncState(
    val scope: MdbListAuthScope? = null,
    val snapshot: MdbListSyncSnapshot? = null,
    val isLoading: Boolean = false,
    val error: MdbListSyncError? = null,
    val retryAtEpochMs: Long? = null,
    val attemptedAtEpochMs: Long? = null
) {
    val hasLoaded: Boolean
        get() = snapshot?.isInitialized == true
}

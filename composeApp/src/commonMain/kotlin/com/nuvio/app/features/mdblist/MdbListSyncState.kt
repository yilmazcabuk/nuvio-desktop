package com.nuvio.app.features.mdblist

internal fun Throwable.toMdbListSyncError(): MdbListSyncError = when {
    this is MdbListAuthException -> MdbListSyncError.AUTHORIZATION_REVOKED
    this is MdbListDecodingException -> MdbListSyncError.INVALID_RESPONSE
    this is MdbListApiException && status == 429 -> MdbListSyncError.RATE_LIMIT
    else -> MdbListSyncError.UNAVAILABLE
}

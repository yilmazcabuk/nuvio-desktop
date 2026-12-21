package com.nuvio.app.features.mdblist

enum class MdbListAuthError {
    MISSING_CLIENT_ID,
    INVALID_RESPONSE,
    INSUFFICIENT_SCOPE,
    CODE_EXPIRED,
    ACCESS_DENIED,
    AUTHORIZATION_REVOKED
}

data class MdbListAuthScope(val profileId: Int, val generation: Long)

class MdbListAuthException(val error: MdbListAuthError) : Exception(error.name)

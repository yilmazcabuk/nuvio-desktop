package com.nuvio.app.features.servers

/** Keep the session on a transient preflight failure. Retry a rejected call at most once. */
suspend fun <Session : Any, Result> callWithRenewal(
    session: Session,
    renewalDue: Boolean,
    renew: suspend (Session, ServerException?) -> Session?,
    call: suspend (Session) -> Result,
): Result {
    val current = if (renewalDue) {
        try {
            renew(session, null) ?: session
        } catch (error: ServerException) {
            if (error.failure == ServerFailure.AUTH_REQUIRED) throw error
            session
        }
    } else {
        session
    }
    return try {
        call(current)
    } catch (error: ServerException) {
        if (error.failure != ServerFailure.AUTH_REQUIRED) throw error
        val renewed = renew(current, error) ?: throw error
        call(renewed)
    }
}

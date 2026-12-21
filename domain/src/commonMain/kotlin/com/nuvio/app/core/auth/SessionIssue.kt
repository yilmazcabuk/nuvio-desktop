package com.nuvio.app.core.auth

private val invalidSessionMarkers = listOf(
    "session not found",
    "session_not_found",
    "invalid session",
    "invalid token",
    "invalid jwt",
    "user not found",
    "user does not exist",
)

private val invalidRefreshMarkers = listOf(
    "invalid refresh token",
    "refresh token is not valid",
    "refresh token not found",
    "refresh_token_not_found",
    "invalid_grant",
    "session not found",
    "session_not_found",
    "invalid session",
)

/** Classify observed backend failures without treating temporary connectivity loss as rejection. */
class SessionIssue(private val status: Int?, description: String) {
    private val messages = description.lowercase()

    val tokenExpired: Boolean get() = "jwt expired" in messages

    val invalidSession: Boolean
        get() = status == 401 || invalidSessionMarkers.any(messages::contains) || deletedAccount

    val invalidRefresh: Boolean
        get() = status in setOf(400, 401, 403) && invalidRefreshMarkers.any(messages::contains)

    val deletedAccount: Boolean
        get() = (
            "user" in messages &&
                ("does not exist" in messages || "not found" in messages || "deleted" in messages)
            ) || (
            "foreign key" in messages &&
                ("auth.users" in messages || "user_id" in messages)
            )
}

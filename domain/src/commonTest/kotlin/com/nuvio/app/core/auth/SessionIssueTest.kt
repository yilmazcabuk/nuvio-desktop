package com.nuvio.app.core.auth

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionIssueTest {
    @Test
    fun transportErrorsRetainAccessButDefinitiveRejectionsInvalidateTheSession() {
        assertFalse(SessionIssue(503, "invalid token service unavailable").invalidRefresh)
        assertFalse(SessionIssue(400, "temporarily unavailable").invalidRefresh)
        assertTrue(SessionIssue(403, "Refresh_Token_Not_Found").invalidRefresh)
        assertTrue(SessionIssue(401, "").invalidSession)
        assertTrue(SessionIssue(null, "JWT expired").tokenExpired)
        assertTrue(SessionIssue(null, "Foreign key violated for auth.users").deletedAccount)
    }
}

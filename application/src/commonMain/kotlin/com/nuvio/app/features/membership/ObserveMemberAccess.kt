package com.nuvio.app.features.membership

import com.nuvio.app.core.auth.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ObserveMemberAccess(
    private val scope: CoroutineScope,
    private val account: StateFlow<AuthState>,
    private val verification: VerifyMemberAccess,
) {
    private val refreshGeneration = MutableStateFlow(0L)
    private val started = MutableStateFlow(false)

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        verification.restore()
        scope.launch {
            combine(account, refreshGeneration) { _, _ -> Unit }
                .collectLatest { verification.load() }
        }
        scope.launch {
            while (true) {
                delay(VerifyMemberAccess.VERIFICATION_INTERVAL_MS)
                refreshIfStale()
            }
        }
    }

    fun refresh() {
        ensureStarted()
        refreshGeneration.update { it + 1L }
    }

    fun refreshIfStale() {
        ensureStarted()
        if (verification.isStale(account.value)) refresh()
    }
}

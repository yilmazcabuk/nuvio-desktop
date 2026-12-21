package com.nuvio.app.features.membership

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

object MembershipOverviewRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("MembershipOverviewRepository")
    private val refreshGeneration = MutableStateFlow(0L)
    private val overview = LoadMembershipOverview(
        fetch = MembershipOverviewRemoteDataSource::getMembershipOverview,
        onFailure = { log.w(it) { "Unable to load membership overview" } },
    )
    val state = overview.state
    private var started = false

    fun ensureStarted() {
        if (started) return
        started = true
        scope.launch {
            combine(AuthRepository.state, refreshGeneration) { auth, _ -> auth }
                .collectLatest(overview::load)
        }
    }

    fun refresh() {
        ensureStarted()
        refreshGeneration.value += 1L
    }
}

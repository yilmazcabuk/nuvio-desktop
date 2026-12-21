package com.nuvio.app.features.membership

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.time.EpisodeReleaseDatePlatform
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object MemberAccessRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("MemberAccessRepository")
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshGeneration = MutableStateFlow(0L)
    private val verification = VerifyMemberAccess(
        lock = object : MemberAccessLock {
            private val lock = SynchronizedObject()
            override fun <T> locked(action: () -> T): T = synchronized(lock) { action() }
        },
        currentAuth = { AuthRepository.state.value },
        loadCached = ::loadCached,
        fetch = MemberAccessRemoteDataSource::getMemberAccess,
        save = ::saveRemote,
        warmAssets = ::warmMemberAssets,
        now = EpisodeReleaseDatePlatform::nowEpochMs,
        onFailure = { log.w(it) { "Unable to verify supporter access. Keeping cached access." } },
    )
    val access = verification.access
    val verifiedAccess = verification.verifiedAccess
    private val started = MutableStateFlow(false)

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        verification.restore()
        scope.launch {
            combine(AuthRepository.state, refreshGeneration) { _, _ -> Unit }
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
        if (verification.isStale(AuthRepository.state.value)) refresh()
    }

    fun clearLocalState() {
        verification.clear { MemberAssetStorage.clearAccess() }
        ProfileBackgroundRepository.invalidate()
    }

    private fun loadCached(userId: String): MemberAccess? {
        val stored = loadStoredAccess() ?: return null
        if (stored.userId != userId) return null
        return stored.toMemberAccess()
    }

    private fun loadStoredAccess(): StoredMemberAccess? {
        if (ServerConfigurationRepository.active.value.isNuvioApi) return null
        val payload = MemberAssetStorage.loadAccessPayload() ?: return null
        return runCatching { json.decodeFromString<StoredMemberAccess>(payload) }.getOrNull()
    }

    private fun StoredMemberAccess.toMemberAccess(): MemberAccess {
        val tier = this.tier?.let { name -> MemberTier.entries.firstOrNull { it.name == name } }
            ?: return MemberAccess.None
        val decodedEntitlements = this.entitlements
            .mapNotNull { name -> CosmeticEntitlement.entries.firstOrNull { it.name == name } }
            .toSet()
        return MemberAccess(
            tier = tier,
            entitlements = CosmeticEntitlements(decodedEntitlements),
        )
    }

    private fun warmMemberAssets(access: MemberAccess) {
        if (access.entitlements.includes(CosmeticEntitlement.PROFILE_BACKGROUNDS)) {
            ProfileBackgroundRepository.ensureLoaded()
        }
    }

    private fun saveRemote(userId: String, remote: MemberAccess) {
        MemberAssetStorage.saveAccessPayload(
            json.encodeToString(
                StoredMemberAccess(
                    userId = userId,
                    tier = remote.tier?.name,
                    entitlements = remote.entitlements.names(),
                ),
            ),
        )
    }
}

@Serializable
private data class StoredMemberAccess(
    val userId: String,
    val tier: String? = null,
    val entitlements: Set<String> = emptySet(),
)

package com.nuvio.app.features.party

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.sync.AppForegroundMonitor
import com.nuvio.app.core.sync.AppVisibility
import com.nuvio.app.core.sync.SyncClientIdentity
import com.nuvio.app.features.profiles.AvatarRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.storageRootUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.TimeSource

internal object AppPartyEnvironment : PartyEnvironment {
    override val signInChanges get() = AuthRepository.state.map { it.signedIn() }
    override val serverSupportsParty get() = ServerConfigurationRepository.active.map { it.capabilities.watchParty }
    override val foregroundEvents get() = AppForegroundMonitor.events()
        .flowOn(Dispatchers.Main)
        .filter { it == AppVisibility.Foreground }
        .map { Unit }

    private fun AuthState.signedIn(): Boolean = this is AuthState.Authenticated && !isAnonymous

    override fun isSignedIn(): Boolean = AuthRepository.state.value.signedIn()
    override fun supportsParty(): Boolean = ServerConfigurationRepository.active.value.capabilities.watchParty
    override fun deviceId(): String = SyncClientIdentity.currentClientId()
    override fun profileIndex(): Int? = ProfileRepository.state.value.activeProfile?.profileIndex

    override suspend fun identity(): PartyIdentity {
        val profile = ProfileRepository.state.value.activeProfile
        val server = ServerConfigurationRepository.active.value
        return partyIdentity(
            deviceId = deviceId(),
            profileName = profile?.name,
            avatarUrl = profile?.let { AvatarRepository.shareableImageUrl(it) },
            avatarColor = profile?.avatarColorHex,
            profileIndex = profile?.profileIndex,
            trustedStorageRoot = if (server.isNuvioApi) server.storageRootUrl else null,
        )
    }
}

typealias PartyUiState = PartySessionState

object PartyRepository {
    private val log = Logger.withTag("Party")
    private val session: ManagePartySession = ManagePartySession(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
        remote = PartyApi,
        environment = AppPartyEnvironment,
        clock = PartyClock(TimeSource.Monotonic) { Clock.System.now().toEpochMilliseconds() },
        openChannel = { id, member -> PartyConnectionAdapter(PartyChannel(id, member)) },
        chat = PartyChat.session,
        stopCompanion = { PartyCompanion.stop() },
        onFailure = { error, message -> log.w(error) { message } },
    )

    val state = session.state
    val playback = session.playback
    val events = session.events
    val notices = session.notices
    val sharedStream = session.sharedStream
    val available = session.available
    val isSupported get() = session.isSupported
    val canUse get() = session.canUse

    internal suspend fun followPlayback(player: PartyPlaybackDevice) {
        FollowPartyPlayback(session, TimeSource.Monotonic) { message -> log.i { message } }.run(player)
    }

    fun nowMs(): Long = session.nowMs()
    suspend fun create(media: PartyMedia): PartyError? = session.create(media)
    suspend fun join(code: String): PartyError? = session.join(code)
    suspend fun preview(code: String): PartyPreview = session.preview(code)
    fun leave() = session.leave()
    fun end() = session.end()
    fun removeMember(memberId: String) = session.removeMember(memberId)
    fun setHostOnly(enabled: Boolean) = session.setHostOnly(enabled)
    fun setSharing(enabled: Boolean) = session.setSharing(enabled)
    fun shareStream(stream: PartyStream?) = session.shareStream(stream)
    fun publishPlayback(paused: Boolean, positionMs: Long, rate: Float) = session.publishPlayback(paused, positionMs, rate)
    fun publishMedia(media: PartyMedia, positionMs: Long) = session.publishMedia(media, positionMs)
    fun setLocalStatus(status: PartyMemberStatus, mediaKey: String?, behindMs: Long? = null) =
        session.setLocalStatus(status, mediaKey, behindMs)
}

fun partyInviteLink(code: String): String = partyInviteLink(code, ServerConfigurationRepository.active.value.isCustom)

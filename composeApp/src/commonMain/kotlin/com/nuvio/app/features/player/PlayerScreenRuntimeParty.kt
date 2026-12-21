package com.nuvio.app.features.player

import androidx.compose.animation.AnimatedVisibility
import com.nuvio.app.features.party.OwnSeek
import com.nuvio.app.features.party.PartyMember
import com.nuvio.app.features.party.AvatarStack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.party.ActiveParty
import com.nuvio.app.features.party.PartyAction
import com.nuvio.app.core.sync.AppForegroundMonitor
import com.nuvio.app.core.sync.AppVisibility
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.party.PartyChat
import com.nuvio.app.features.party.PartyEvent
import com.nuvio.app.features.party.PartyMedia
import com.nuvio.app.features.party.PartyMemberStatus
import com.nuvio.app.features.party.PartyNotice
import com.nuvio.app.features.party.PartyPanel
import com.nuvio.app.features.party.PartyPlayback
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.party.PartySource
import com.nuvio.app.features.party.PartyStream
import com.nuvio.app.features.party.PARTY_DESCRIPTION_LIMIT
import com.nuvio.app.features.party.PartyMediaChange
import com.nuvio.app.features.party.PartyPlaybackDevice
import com.nuvio.app.features.party.changeFrom
import com.nuvio.app.features.party.projectedPositionMs
import com.nuvio.app.features.party.shouldPauseOnExit
import com.nuvio.app.features.party.toPartyStream
import com.nuvio.app.features.party.PartySync
import com.nuvio.app.features.party.message
import com.nuvio.app.features.party.UnreadBadge
import com.nuvio.app.features.party.messageRes
import com.nuvio.app.features.party.partyMediaKey
import com.nuvio.app.isDesktop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.party_action_paused
import nuvio.composeapp.generated.resources.party_action_resumed
import nuvio.composeapp.generated.resources.party_action_seeked
import nuvio.composeapp.generated.resources.party_action_speed
import nuvio.composeapp.generated.resources.party_behind
import nuvio.composeapp.generated.resources.party_caught_up
import nuvio.composeapp.generated.resources.party_host_only_note
import nuvio.composeapp.generated.resources.party_paused_for_you
import nuvio.composeapp.generated.resources.party_reconnecting
import nuvio.composeapp.generated.resources.party_waiting
import nuvio.composeapp.generated.resources.party_waiting_for
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds

internal val PlayerScreenRuntime.partyKey: String
    get() = partyMediaKey(parentMetaType, parentMetaId, activeSeasonNumber, activeEpisodeNumber)

internal val PlayerScreenRuntime.isPartySynced: Boolean
    get() = PartyRepository.state.value.party?.media?.key == partyKey

internal val PlayerScreenRuntime.isPartyControlLocked: Boolean
    get() = PartyRepository.state.value.party?.let { party -> !party.canControl && party.media.key == partyKey } == true

internal fun PlayerScreenRuntime.partyBlocksControl(): Boolean {
    if (!isPartyControlLocked) return false
    scope.launch { showPartyMessage(getString(Res.string.party_host_only_note)) }
    return true
}

internal fun PlayerScreenRuntime.showPartyMessage(message: String) {
    if (isDesktop) {
        partyMessage = message
        partyMessageToken += 1L
    } else {
        showGestureMessage(message)
    }
}

internal fun PlayerScreenRuntime.openPartyPanel() {
    if (PartyChat.unread.value > 0) showPartyChat = true
    showPartyPanel = true
    if (!isDesktop) controlsVisible = false
    partyPanelToken += 1L
    controlsActivityTick += 1
}

internal fun PlayerScreenRuntime.switchPartyMedia() {
    PartyRepository.publishMedia(currentPartyMedia(), positionMs = playbackSnapshot.positionMs)
}

internal fun PlayerScreenRuntime.watchWithParty() {
    val media = PartyRepository.state.value.party?.media ?: return
    showPartyPanel = false
    flushWatchProgress()
    args.onOpenPartyMedia(media)
}

internal fun PlayerScreenRuntime.catchUpWithParty() {
    partyBehind = false
    showPartyPanel = false
}

internal fun PlayerScreenRuntime.leaveParty() {
    showPartyPanel = false
    PartyRepository.leave()
}

internal fun PlayerScreenRuntime.endParty() {
    showPartyPanel = false
    PartyRepository.end()
}

internal fun PlayerScreenRuntime.toggleOwnPlayback(revealControls: Boolean = true) {
    if (revealControls) controlsVisible = true
    when {
        shouldPlay -> {
            partyBehind = true
            shouldPlay = false
            playerController?.pause()
        }
        partyBehind -> {
            shouldPlay = true
            playerController?.play()
        }
        else -> partyBlocksControl()
    }
}

internal fun PlayerScreenRuntime.ownSeekTarget(targetMs: Long): Long? {
    val playback = PartyRepository.playback.value ?: return targetMs
    val partyPositionMs = PartySync.expectedPositionMs(playback, PartyRepository.nowMs(), playbackSnapshot.durationMs)
    return when (val seek = PartySync.ownSeek(targetMs, partyPositionMs, partyBehind)) {
        is OwnSeek.Behind -> {
            partyBehind = true
            seek.positionMs
        }
        OwnSeek.CatchUp -> {
            partyBehind = false
            null
        }
        OwnSeek.Blocked -> {
            partyBlocksControl()
            null
        }
    }
}

internal fun PlayerScreenRuntime.currentPartyMedia(): PartyMedia = PartyMedia(
    type = contentType ?: parentMetaType,
    metaId = parentMetaId,
    metaType = parentMetaType,
    videoId = activeVideoId,
    season = activeSeasonNumber,
    episode = activeEpisodeNumber,
    title = title,
    episodeTitle = activeEpisodeTitle,
    description = activePauseDescription?.take(PARTY_DESCRIPTION_LIMIT),
    poster = poster,
    background = background,
    logo = logo,
    source = PartySource(
        infoHash = activeTorrentInfoHash,
        fileIdx = activeTorrentFileIdx,
        filename = activeSourceFilename ?: activeTorrentFilename,
        bingeGroup = currentStreamBingeGroup,
        addonId = activeProviderAddonId,
        name = activeStreamTitle,
    ),
)

internal fun PlayerScreenRuntime.currentPartyStream(): PartyStream? = activeStream?.toPartyStream(
    mediaKey = partyKey,
    url = activeSourceUrl,
    audioUrl = activeSourceAudioUrl,
    headers = activeSourceHeaders,
    responseHeaders = activeSourceResponseHeaders,
    filename = activeSourceFilename,
    streamType = activeStreamType,
)

internal fun PlayerScreenRuntime.partyBaseRate(): Float =
    PartyRepository.playback.value?.rate ?: playbackSnapshot.playbackSpeed

internal fun PlayerScreenRuntime.currentPlaybackPositionMs(): Long =
    playbackSnapshot.projectedPositionMs(playbackSnapshotMark?.elapsedNow()?.inWholeMilliseconds)

internal fun PlayerScreenRuntime.publishPartyPlayback(
    positionMs: Long = currentPlaybackPositionMs(),
    rate: Float = partyBaseRate(),
) {
    if (!isPartySynced) return
    PartyRepository.publishPlayback(paused = !shouldPlay, positionMs = positionMs, rate = rate)
}

internal fun PlayerScreenRuntime.startParty() {
    scope.launch {
        val error = PartyRepository.create(currentPartyMedia()) ?: return@launch
        val message = getString(error.messageRes)
        if (isDesktop) showPartyMessage(message) else NuvioToastController.show(message)
    }
}

private fun PlayerScreenRuntime.applyPartyPaused(paused: Boolean, force: Boolean) {
    if (!force && shouldPlay == !paused) return
    shouldPlay = !paused
    if (paused) playerController?.pause() else playerController?.play()
}

private fun PlayerScreenRuntime.handlePartyMediaChange(media: PartyMedia) {
    when (val change = media.changeFrom(partyKey, parentMetaId, isSeries, nextEpisodeInfo, playerMetaVideos)) {
        PartyMediaChange.Unchanged -> Unit
        PartyMediaChange.PlayNext -> playNextEpisode()
        is PartyMediaChange.SelectEpisode -> {
            episodeStreamsPanelState = EpisodeStreamsPanelState(showStreams = true, selectedEpisode = change.video)
            showEpisodesPanel = true
            showPartyPanel = false
        }
        PartyMediaChange.DifferentTitle -> {
            showPartyChat = false
            showPartyPanel = true
            partyPanelToken += 1L
        }
    }
}

@Composable
internal fun PlayerScreenRuntime.BindPartyEffects() {
    // This binding belongs to the player session, including background PiP.
    val partyState by PartyRepository.state.collectAsState()
    val partyId = partyState.party?.id
    val key = partyKey
    val sharing = partyState.party?.let { it.isHost && it.sharing } == true
    val sharedStream = if (sharing) currentPartyStream() else null

    DisposableEffect(playerController) {
        val source = playerController as? PlayerSystemControlSource
        // System controls follow the same party rules as the in-player controls.
        source?.setSystemControlHandler(object : PlayerSystemControlHandler {
            override fun handleSetPlaying(playing: Boolean): Boolean {
                if (!isPartySynced) return false
                setPlaybackPlaying(playing)
                return true
            }

            override fun handleSeekTo(positionMs: Long): Boolean {
                if (!isPartySynced) return false
                val targetMs = if (isPartyControlLocked) ownSeekTarget(positionMs) else positionMs
                if (targetMs != null) {
                    playerController?.seekTo(targetMs)
                    scheduleProgressSyncAfterSeek()
                    publishPartyPlayback(positionMs = targetMs)
                }
                return true
            }

            override fun handleSeekBy(offsetMs: Long): Boolean {
                if (!isPartySynced) return false
                this@BindPartyEffects.seekBy(offsetMs)
                return true
            }
        })
        onDispose { source?.setSystemControlHandler(null) }
    }

    LaunchedEffect(sharing, sharedStream) {
        if (sharing) PartyRepository.shareStream(sharedStream)
    }

    LaunchedEffect(key) {
        partyBehind = false
        val previous = partyPreviousKey
        partyPreviousKey = key
        val party = PartyRepository.state.value.party ?: return@LaunchedEffect
        if (previous != null && previous != key && party.media.key == previous) {
            PartyRepository.publishMedia(currentPartyMedia(), positionMs = 0L)
        }
    }

    LaunchedEffect(Unit) {
        PartyRepository.events.collect { event ->
            if (isDesktop) showPartyMessage(event.message())
            if (event is PartyEvent.MediaChanged) handlePartyMediaChange(event.media)
        }
    }

    LaunchedEffect(Unit) {
        if (isDesktop) return@LaunchedEffect
        AppForegroundMonitor.events().collect { visibility ->
            partyAppInBackground = visibility == AppVisibility.Background
        }
    }

    LaunchedEffect(partyId) {
        if (partyId == null) {
            clearPartyNudge()
            return@LaunchedEffect
        }

        PartyRepository.followPlayback(PartyPlaybackAdapter(this@BindPartyEffects))
    }

    DisposableEffect(Unit) {
        onDispose {
            val party = PartyRepository.state.value.party ?: return@onDispose
            val playback = PartyRepository.playback.value

            if (playback != null && party.shouldPauseOnExit(partyKey, playback)) {
                PartyRepository.publishPlayback(paused = true, positionMs = playbackSnapshot.positionMs, rate = playback.rate)
            }
            PartyRepository.setLocalStatus(PartyMemberStatus.Browsing, null)
        }
    }
}

private class PartyPlaybackAdapter(private val runtime: PlayerScreenRuntime) : PartyPlaybackDevice {
    override val playbackSnapshot get() = runtime.playbackSnapshot
    override val partyKey get() = runtime.partyKey
    override val hasController get() = runtime.playerController != null
    override val hasError get() = runtime.errorMessage != null
    override val partyAppInBackground get() = runtime.partyAppInBackground
    override val keepsPlaybackInBackground
        get() = (runtime.playerController as? PlayerSystemControlSource)?.keepsPlaybackInBackground == true
    override val initialLoadCompleted get() = runtime.initialLoadCompleted
    override val isScrubbingTimeline get() = runtime.isScrubbingTimeline
    override var shouldPlay: Boolean
        get() = runtime.shouldPlay
        set(value) { runtime.shouldPlay = value }
    override var partyBehind: Boolean
        get() = runtime.partyBehind
        set(value) { runtime.partyBehind = value }
    override var partyBehindMs: Long?
        get() = runtime.partyBehindMs
        set(value) { runtime.partyBehindMs = value }
    override var partyRateNudge: Float?
        get() = runtime.partyRateNudge
        set(value) { runtime.partyRateNudge = value }

    override fun currentPlaybackPositionMs() = runtime.currentPlaybackPositionMs()
    override fun applyPartyPaused(paused: Boolean, force: Boolean) = runtime.applyPartyPaused(paused, force)
    override fun clearPartyNudge(playback: PartyPlayback?) = runtime.clearPartyNudge(playback)
    override fun seekTo(positionMs: Long) { runtime.playerController?.seekTo(positionMs) }
    override fun setPlaybackSpeed(rate: Float) { runtime.playerController?.setPlaybackSpeed(rate) }
    override suspend fun showCaughtUp() = runtime.showPartyMessage(getString(Res.string.party_caught_up))
}

private fun PlayerScreenRuntime.clearPartyNudge(playback: PartyPlayback? = PartyRepository.playback.value) {
    if (partyRateNudge == null) return
    partyRateNudge = null
    playerController?.setPlaybackSpeed(playback?.rate ?: 1f)
}

@Composable
internal fun BoxScope.RenderParty(
    runtime: PlayerScreenRuntime,
    panelWidth: Dp,
    modal: Boolean,
    panelVisible: Boolean,
) {
    val partyState by PartyRepository.state.collectAsStateWithLifecycle()
    val playback by PartyRepository.playback.collectAsStateWithLifecycle()
    val unread by PartyChat.unread.collectAsStateWithLifecycle()
    val notice = rememberPartyNotice()
    val party = partyState.party
    runtime.run {
        if (party != null) {
            PartyStatusPill(
                visible = (controlsVisible || partyPillPinned(party, playback, notice)) && !playerControlsLocked && !showPartyPanel,
                members = party.members,
                unread = unread,
                message = partyPillMessage(party, playback, notice),
                onClick = { openPartyPanel() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeContent.only(WindowInsetsSides.Top))
                    .padding(top = metrics.verticalPadding / 4 + 8.dp),
            )
        }
        PartyPanel(
            visible = panelVisible,
            width = panelWidth,
            modal = modal,
            state = partyState,
            showChat = showPartyChat,
            onShowChatChange = { showPartyChat = it },
            playerMedia = currentPartyMedia(),
            isSupported = PartyRepository.available.collectAsStateWithLifecycle().value,
            canStart = PartyRepository.canUse,
            onStart = { startParty() },
            onSwitchParty = { switchPartyMedia() },
            onWatchWithParty = { watchWithParty() },
            onLeave = { leaveParty() },
            onEnd = { endParty() },
            onRemove = { member -> PartyRepository.removeMember(member.id) },
            onHostOnlyChange = { enabled -> PartyRepository.setHostOnly(enabled) },
            canShareStream = currentPartyStream() != null,
            onSharingChange = { enabled -> PartyRepository.setSharing(enabled) },
            behindMs = if (partyBehind) partyBehindMs ?: 0L else null,
            onCatchUp = { catchUpWithParty() },
            onDismiss = { showPartyPanel = false },
        )
    }
}

@Composable
internal fun rememberPartyNotice(): PartyNotice? {
    var notice by remember { mutableStateOf<PartyNotice?>(null) }
    LaunchedEffect(Unit) {
        PartyRepository.notices.collectLatest { next ->
            notice = next
            delay(NOTICE_DURATION)
            notice = null
        }
    }
    return notice
}

internal fun PlayerScreenRuntime.partyPillPinned(party: ActiveParty, playback: PartyPlayback?, notice: PartyNotice?): Boolean =
    party.waitingNames(playback).isNotEmpty() || !party.connected || notice != null || (partyBehind && !shouldPlay)

@Composable
internal fun PlayerScreenRuntime.partyPillMessage(party: ActiveParty, playback: PartyPlayback?, notice: PartyNotice?): String? {
    val waitingNames = party.waitingNames(playback)
    return when {
        !party.connected -> stringResource(Res.string.party_reconnecting)
        waitingNames.isNotEmpty() -> stringResource(Res.string.party_waiting_for, waitingNames.joinToString())
        playback?.waiting == true -> stringResource(Res.string.party_waiting)
        notice != null -> notice.text()
        partyBehind && !shouldPlay -> stringResource(Res.string.party_paused_for_you)
        partyBehind -> partyBehindMs?.let { stringResource(Res.string.party_behind, formatPlaybackTime(it)) }
        else -> null
    }
}

@Composable
private fun PartyNotice.text(): String = when (action) {
    PartyAction.Paused -> stringResource(Res.string.party_action_paused, name)
    PartyAction.Resumed -> stringResource(Res.string.party_action_resumed, name)
    PartyAction.Seeked -> stringResource(Res.string.party_action_seeked, name, formatPlaybackTime(positionMs))
    PartyAction.Speed -> stringResource(Res.string.party_action_speed, name, formatPlaybackSpeedLabel(rate))
}

private fun ActiveParty.waitingNames(playback: PartyPlayback?): List<String> {
    if (playback?.paused != true || !playback.waiting) return emptyList()
    return PartySync.waitingMemberIds(this, emptySet())
        .filter { it != memberId }
        .mapNotNull { id -> member(id)?.displayName }
}

@Composable
private fun PartyStatusPill(
    visible: Boolean,
    members: List<PartyMember>,
    unread: Int,
    message: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .animateContentSize()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarStack(
                members = members,
                size = 28.dp,
                ringColor = Color.Black.copy(alpha = 0.5f),
            )
            UnreadBadge(count = unread, icon = true)
            AnimatedContent(
                targetState = message,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 }) togetherWith
                        (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 2 })
                },
            ) { text ->
                if (text != null) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge.copy(
                            shadow = Shadow(color = Color.Black.copy(alpha = 0.8f), blurRadius = 12f),
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val NOTICE_DURATION = 3_000.milliseconds

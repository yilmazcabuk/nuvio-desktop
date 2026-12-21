package com.nuvio.app.features.servers

import co.touchlab.kermit.Logger
import com.nuvio.app.features.player.AndroidPlaybackEngine
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.isIos
import com.nuvio.app.core.sync.LocalTransitionLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

private val playbackLog = Logger.withTag("ServerPlayback")

internal val ServerPlayback: PlayServerMedia = PlayServerMedia(
    servers = ServerRepository,
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    lock = LocalTransitionLock(),
    capabilities = {
        ServerPlayerCapabilities(
            directPlayAll = isIos ||
                PlayerSettingsRepository.uiState.value.androidPlaybackEngine == AndroidPlaybackEngine.Libmpv,
        )
    },
    nowMs = { Clock.System.now().toEpochMilliseconds() },
    info = { message -> playbackLog.i { message } },
    warn = { message -> playbackLog.w { message } },
)

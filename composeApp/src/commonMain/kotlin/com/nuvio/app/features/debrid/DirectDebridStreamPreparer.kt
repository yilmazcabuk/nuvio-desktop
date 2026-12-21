package com.nuvio.app.features.debrid

import co.touchlab.kermit.Logger
import com.nuvio.app.features.player.PlayerSettingsUiState
import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamAutoPlaySelector
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.epochMs

object DirectDebridStreamPreparer {
    private val log = Logger.withTag("DirectDebridPreparer")
    private val preparation = PrepareDebridStreams(
        resolver = DirectDebridPlaybackResolver,
        snapshot = DebridSettingsRepository::snapshot,
        epochMs = ::epochMs,
        budgetReached = { log.d { "Instant playback preparation reached the local debrid budget" } },
        failed = { error -> log.d(error) { "Instant playback preparation failed" } },
    )

    suspend fun prepare(
        streams: List<StreamItem>,
        season: Int?,
        episode: Int?,
        playerSettings: PlayerSettingsUiState,
        installedAddonNames: Set<String>,
        onPrepared: (original: StreamItem, prepared: StreamItem) -> Unit,
    ) {
        preparation.prepare(streams, season, episode, { eligible, limit ->
            prioritizeCandidates(eligible, limit, playerSettings, installedAddonNames)
        }, onPrepared)
    }

    internal fun prioritizeCandidates(
        streams: List<StreamItem>,
        limit: Int,
        playerSettings: PlayerSettingsUiState,
        installedAddonNames: Set<String>,
    ): List<StreamItem> {
        return DebridPreparation.prioritizeCandidates(
            streams, limit, playerSettings.streamAutoPlayMode, playerSettings.streamAutoPlayRegex,
        ) {
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = streams,
                mode = playerSettings.streamAutoPlayMode,
                regexPattern = playerSettings.streamAutoPlayRegex,
                source = playerSettings.streamAutoPlaySource,
                installedAddonNames = installedAddonNames,
                selectedAddons = playerSettings.streamAutoPlaySelectedAddons,
                selectedPlugins = playerSettings.streamAutoPlaySelectedPlugins,
            )
        }
    }

    fun replacePreparedStream(
        groups: List<AddonStreamGroup>,
        original: StreamItem,
        prepared: StreamItem,
        eligibleGroupIds: Set<String>? = null,
    ): List<AddonStreamGroup> {
        return DebridPreparation.replacePreparedStream(groups, original, prepared, eligibleGroupIds)
    }
}

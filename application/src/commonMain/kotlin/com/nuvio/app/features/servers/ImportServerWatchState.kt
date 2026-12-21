package com.nuvio.app.features.servers

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry

class ImportServerWatchState(
    private val connection: (String) -> ServerConnection?,
    private val sourceLabel: (ServerConnection) -> String,
    private val applyProgress: (List<WatchProgressEntry>) -> Unit,
    private val isWatched: (String, String, Int?, Int?) -> Boolean,
    private val markWatched: (List<WatchedItem>) -> Unit,
    private val unmarkWatched: (List<WatchedItem>) -> Unit,
) {
    fun apply(details: ServerItemDetails) {
        val meta = details.meta
        val ref = ServerItemRef.parse(meta.id) ?: return
        val connection = connection(ref.connectionId)?.takeIf { it.importWatchState } ?: return
        val label = sourceLabel(connection)
        val isSeries = meta.type == ServerMediaKind.SERIES.contentType

        applyProgress(
            details.userStates
                .filter { !it.played && it.positionMs > 0L && it.durationMs > 0L && it.lastPlayedEpochMs != null }
                .map { state -> state.toEntry(meta, isSeries, label, connection.id) },
        )

        val (played, unplayed) = details.userStates
            .filter { !isSeries || (it.season != null && it.episode != null) }
            .partition { it.played }
        markWatched(
            played.filterNot { it.isWatched(meta, isSeries) }.map { it.toWatchedItem(meta, isSeries) },
        )
        unmarkWatched(
            unplayed.filter { it.isWatched(meta, isSeries) }.map { it.toWatchedItem(meta, isSeries) },
        )
    }

    private fun ServerUserState.isWatched(meta: MetaDetails, isSeries: Boolean): Boolean =
        isWatched(meta.id, meta.type, season.takeIf { isSeries }, episode.takeIf { isSeries })

    private fun ServerUserState.toWatchedItem(meta: MetaDetails, isSeries: Boolean): WatchedItem = WatchedItem(
        id = meta.id,
        type = meta.type,
        name = meta.name,
        poster = meta.poster,
        season = season.takeIf { isSeries },
        episode = episode.takeIf { isSeries },
        videoId = videoId.takeIf { isSeries },
        markedAtEpochMs = lastPlayedEpochMs ?: 0L,
    )

    private fun ServerUserState.toEntry(
        meta: MetaDetails,
        isSeries: Boolean,
        label: String,
        connectionId: String,
    ): WatchProgressEntry = WatchProgressEntry(
        contentType = meta.type,
        parentMetaId = meta.id,
        parentMetaType = meta.type,
        videoId = videoId,
        title = meta.name,
        logo = meta.logo,
        poster = meta.poster,
        background = meta.background,
        seasonNumber = season.takeIf { isSeries },
        episodeNumber = episode.takeIf { isSeries },
        episodeTitle = title.takeIf { isSeries },
        lastPositionMs = positionMs,
        durationMs = durationMs,
        lastUpdatedEpochMs = lastPlayedEpochMs ?: 0L,
        providerName = label,
        providerAddonId = "server:$connectionId",
    )
}

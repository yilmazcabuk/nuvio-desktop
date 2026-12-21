package com.nuvio.app.features.servers

import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository

internal val ServerUserStateProjection = ImportServerWatchState(
    connection = ServerRepository::connection,
    sourceLabel = ServerRepository::sourceLabel,
    applyProgress = WatchProgressRepository::applyExternalProgress,
    isWatched = WatchedRepository::isWatched,
    markWatched = WatchedRepository::markWatchedLocally,
    unmarkWatched = WatchedRepository::unmarkWatchedLocally,
)

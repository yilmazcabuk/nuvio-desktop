package com.nuvio.app.features.servers

import co.touchlab.kermit.Logger
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.servers_watched_failed
import org.jetbrains.compose.resources.getString

private val watchedLog = Logger.withTag("ServerWatched")

internal val ServerWatched: UpdateServerWatched = UpdateServerWatched(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    servers = ServerRepository,
    enabled = ServerRepository::enabledConnections,
    connection = ServerRepository::connection,
    matcher = { ServerMatcher.shared },
    mark = { WatchedRepository.markWatchedLocally(it) },
    unmark = { WatchedRepository.unmarkWatchedLocally(it) },
    clearFullyWatched = { id, type -> WatchedRepository.updateFullyWatchedSeries(id, type, isFullyWatched = false) },
    detailsFor = { ref -> ServerCatalog.details(ref) },
    importWatchState = { details -> ServerUserStateProjection.apply(details) },
    reconcile = { meta -> WatchedRepository.reconcileSeriesWatchedState(meta, CurrentDateProvider.todayIsoDate()) },
    reportFailure = { NuvioToastController.show(getString(Res.string.servers_watched_failed)) },
    info = { message -> watchedLog.i { message } },
    warn = { error, message -> watchedLog.w(error) { message } },
)

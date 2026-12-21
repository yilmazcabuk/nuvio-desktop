package com.nuvio.app.features.servers

import co.touchlab.kermit.Logger
import com.nuvio.app.core.sync.LocalTransitionLock
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.tmdb.TmdbService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

internal object ServerMatcher {
    private val log = Logger.withTag("ServerMatcher")
    val shared = create()

    fun create(
        cachedMeta: (String, String) -> MetaDetails? = MetaDetailsRepository::peek,
        fetchMeta: suspend (String, String) -> MetaDetails? = { type, id -> MetaDetailsRepository.fetch(type, id) },
        originalTitle: (Long, ServerMediaKind) -> String? = { id, kind ->
            TmdbMetadataService.cachedOriginalTitle(id.toString(), kind.contentType)
        },
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    ) = MatchServerTitles(
        servers = ServerRepository,
        revision = { ServerRepository.uiState.value.revision },
        cachedMeta = cachedMeta,
        fetchMeta = fetchMeta,
        originalTitle = originalTitle,
        tmdbFromImdb = { id, type -> TmdbService.ensureTmdbId(id, type) },
        imdbFromTmdb = { id, type -> TmdbService.tmdbToImdb(id, type) },
        scope = scope,
        nowMs = nowMs,
        lock = LocalTransitionLock(),
        info = { message -> log.i { message } },
        warn = { error, message -> log.w(error) { message } },
    )
}

package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamClientResolve
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.epochMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.debrid_missing_api_key
import nuvio.composeapp.generated.resources.debrid_not_cached
import nuvio.composeapp.generated.resources.debrid_resolve_failed
import nuvio.composeapp.generated.resources.debrid_stream_stale
import org.jetbrains.compose.resources.getString

object DirectDebridPlaybackResolver : ResolveDebridStream(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    epochMs = ::epochMs,
    snapshot = DebridSettingsRepository::snapshot,
    providerAvailable = { DebridProviderApis.apiFor(it) != null },
    resolveClient = { providerId, stream, apiKey, season, episode ->
        DebridProviderApis.apiFor(providerId)?.resolveClientStream(stream, apiKey, season, episode)
            ?: DirectDebridResolveResult.Error
    },
    isCached = LocalDebridService::isCached,
    resolveTorrent = LocalDebridAddonStreamResolver()::resolve,
)

fun DirectDebridPlayableResult.toastMessage(): String? =
    when (this) {
        is DirectDebridPlayableResult.Success -> null
        DirectDebridPlayableResult.MissingApiKey -> runBlocking { getString(Res.string.debrid_missing_api_key) }
        DirectDebridPlayableResult.NotCached -> runBlocking { getString(Res.string.debrid_not_cached) }
        DirectDebridPlayableResult.Stale -> runBlocking { getString(Res.string.debrid_stream_stale) }
        DirectDebridPlayableResult.Error -> runBlocking { getString(Res.string.debrid_resolve_failed) }
    }

private class LocalDebridAddonStreamResolver(
    private val fileSelector: TorboxFileSelector = TorboxFileSelector(),
    private val premiumizeFileSelector: PremiumizeDirectDownloadFileSelector = PremiumizeDirectDownloadFileSelector(),
) {
    suspend fun resolve(
        stream: StreamItem,
        resolve: StreamClientResolve,
        apiKey: String,
        magnet: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult {
        return when (resolve.service) {
            DebridProviders.TORBOX_ID -> requestTorboxDownload(
                apiKey, magnet, resolve, season, episode, fileSelector,
                fallbackName = stream.behaviorHints.filename?.takeIf { it.isNotBlank() },
                fallbackSize = stream.behaviorHints.videoSize,
            )
            DebridProviders.PREMIUMIZE_ID -> resolvePremiumizeDirectDownload(
                apiKey = apiKey,
                source = magnet,
                resolve = resolve,
                season = season,
                episode = episode,
                fallbackFilename = stream.behaviorHints.filename,
                fallbackSize = stream.behaviorHints.videoSize,
                fileSelector = premiumizeFileSelector,
            )
            else -> DirectDebridResolveResult.Error
        }
    }
}

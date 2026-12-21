package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamClientResolve
import com.nuvio.app.features.streams.StreamDebridCacheState
import com.nuvio.app.features.streams.StreamItem

sealed class DirectDebridPlayableResult {
    data class Success(val stream: StreamItem) : DirectDebridPlayableResult()
    data object MissingApiKey : DirectDebridPlayableResult()
    data object NotCached : DirectDebridPlayableResult()
    data object Stale : DirectDebridPlayableResult()
    data object Error : DirectDebridPlayableResult()
}

sealed class DirectDebridResolveResult {
    data class Success(
        val url: String,
        val filename: String?,
        val videoSize: Long?,
    ) : DirectDebridResolveResult()

    data object MissingApiKey : DirectDebridResolveResult()
    data object NotCached : DirectDebridResolveResult()
    data object Stale : DirectDebridResolveResult()
    data object Error : DirectDebridResolveResult()
}

fun localTorrentResolveCredential(
    settings: DebridSettings,
): DebridServiceCredential? =
    settings.activeResolverCredential
        ?.takeIf { credential -> credential.provider.supports(DebridProviderCapability.LocalTorrentResolve) }

fun StreamItem.debridResolveCacheKey(season: Int?, episode: Int?, settings: DebridSettings): String? {
    val resolve = clientResolve
    if (resolve == null && needsLocalDebridResolve) {
        val account = localTorrentResolveCredential(settings) ?: return null
        val apiKey = account.apiKey.trim().takeIf { it.isNotBlank() } ?: return null
        val identity = infoHash ?: torrentMagnetUri ?: behaviorHints.filename ?: return null
        return listOf(
            account.provider.id,
            apiKey.stableFingerprint(),
            identity.trim().lowercase(),
            fileIdx?.toString().orEmpty(),
            behaviorHints.filename.orEmpty().trim().lowercase(),
            season?.toString().orEmpty(),
            episode?.toString().orEmpty(),
        ).joinToString("|")
    }
    resolve ?: return null
    val providerId = DebridProviders.byId(resolve.service)?.id ?: return null
    if (providerId != settings.activeResolverProviderId) return null
    val apiKey = settings
        .apiKeyFor(providerId)
        .trim()
        .takeIf { it.isNotBlank() }
        ?: return null
    val identity = resolve.infoHash
        ?: resolve.magnetUri
        ?: resolve.torrentName
        ?: resolve.filename
        ?: return null

    return listOf(
        providerId,
        apiKey.stableFingerprint(),
        identity.trim().lowercase(),
        resolve.fileIdx?.toString().orEmpty(),
        (resolve.filename ?: behaviorHints.filename).orEmpty().trim().lowercase(),
        (season ?: resolve.season)?.toString().orEmpty(),
        (episode ?: resolve.episode)?.toString().orEmpty(),
    ).joinToString("|")
}

fun StreamItem.toResolveMetadata(season: Int?, episode: Int?, providerId: String): StreamClientResolve =
    StreamClientResolve(
        type = "torrent",
        infoHash = infoHash,
        fileIdx = fileIdx,
        magnetUri = torrentMagnetUri,
        sources = sources,
        filename = behaviorHints.filename,
        season = season,
        episode = episode,
        service = providerId,
        isCached = debridCacheStatus?.state == StreamDebridCacheState.CACHED,
    )

private fun String.stableFingerprint(): String {
    val hash = fold(1125899906842597L) { acc, char -> (acc * 31L) + char.code }
    return hash.toULong().toString(16)
}

fun StreamItem.withResolvedDebridUrl(result: DirectDebridResolveResult.Success): StreamItem =
    copy(
        url = result.url,
        externalUrl = null,
        behaviorHints = behaviorHints.mergeResolvedDebridHints(result),
        debridResolved = true,
    )

private fun StreamBehaviorHints.mergeResolvedDebridHints(result: DirectDebridResolveResult.Success): StreamBehaviorHints =
    copy(
        filename = result.filename ?: filename,
        videoSize = result.videoSize ?: videoSize,
    )

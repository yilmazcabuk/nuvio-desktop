package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamClientResolve
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CancellationException

internal interface DebridProviderApi {
    val provider: DebridProvider

    suspend fun validateApiKey(apiKey: String): Boolean

    suspend fun startDeviceAuthorization(appName: String): DebridDeviceAuthorization? = null

    suspend fun redeemDeviceAuthorization(deviceCode: String): DebridDeviceAuthorizationTokenResult =
        DebridDeviceAuthorizationTokenResult.Unsupported

    suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult
}

internal object DebridProviderApis {
    private val registered = listOf(
        TorboxDebridProviderApi(),
        PremiumizeDebridProviderApi(),
        RealDebridProviderApi(),
    )

    fun apiFor(providerId: String?): DebridProviderApi? {
        val normalized = DebridProviders.byId(providerId)?.id ?: return null
        return registered.firstOrNull { it.provider.id == normalized }
    }
}

private class TorboxDebridProviderApi(
    private val fileSelector: TorboxFileSelector = TorboxFileSelector(),
) : DebridProviderApi {
    override val provider: DebridProvider = DebridProviders.Torbox

    override suspend fun validateApiKey(apiKey: String): Boolean =
        TorboxApiClient.validateApiKey(apiKey)

    override suspend fun startDeviceAuthorization(appName: String): DebridDeviceAuthorization? {
        val response = TorboxApiClient.startDeviceAuthorization(appName = appName)
        val data = response.body?.takeIf { response.isSuccessful && it.success != false }?.data
            ?: return null
        val deviceCode = data.deviceCode?.takeIf { it.isNotBlank() } ?: return null
        val userCode = data.code?.takeIf { it.isNotBlank() } ?: return null
        val verificationUrl = data.verificationUrl?.takeIf { it.isNotBlank() } ?: return null
        return DebridDeviceAuthorization(
            providerId = provider.id,
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUrl = verificationUrl,
            friendlyVerificationUrl = data.friendlyVerificationUrl?.takeIf { it.isNotBlank() }
                ?: verificationUrl,
            intervalSeconds = data.interval?.coerceAtLeast(1) ?: 5,
            expiresAt = data.expiresAt?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun redeemDeviceAuthorization(deviceCode: String): DebridDeviceAuthorizationTokenResult {
        val normalized = deviceCode.trim()
        if (normalized.isBlank()) return DebridDeviceAuthorizationTokenResult.Failed(null)
        val response = TorboxApiClient.redeemDeviceAuthorization(deviceCode = normalized)
        return torboxDeviceAuthorizationTokenResult(response)
    }

    override suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val magnet = DebridMagnetBuilder.fromClient(resolve)
            ?: return DirectDebridResolveResult.Stale

        return requestTorboxDownload(apiKey, magnet, resolve, season, episode, fileSelector)
    }
}

internal suspend fun requestTorboxDownload(
    apiKey: String,
    magnet: String,
    resolve: StreamClientResolve,
    season: Int?,
    episode: Int?,
    fileSelector: TorboxFileSelector,
    fallbackName: String? = null,
    fallbackSize: Long? = null,
): DirectDebridResolveResult = resolveProviderTorrent<Int>(
    create = {
        val create = TorboxApiClient.createTorrent(apiKey = apiKey, magnet = magnet)
        val id = create.body?.takeIf { it.success != false }?.data?.resolvedTorrentId()
        TorrentCreation(id, create.toFailureForCreate())
    },
    selectFile = { id ->
        val torrent = TorboxApiClient.getTorrent(apiKey = apiKey, id = id)
        val files = torrent.body?.takeIf { torrent.isSuccessful }?.data?.files.orEmpty()
        fileSelector.selectFile(files, resolve, season, episode)?.let { file ->
            file.id?.let { DebridTorrentFile(it, file.displayName(), file.size) }
        }
    },
    download = { id, fileId ->
        val link = TorboxApiClient.requestDownloadLink(apiKey = apiKey, torrentId = id, fileId = fileId)
        link.body?.takeIf { link.isSuccessful }?.let { DebridDownload(it.data) }
    },
    fallbackName = fallbackName,
    fallbackSize = fallbackSize,
)

internal class PremiumizeDebridProviderApi(
    private val fileSelector: PremiumizeDirectDownloadFileSelector = PremiumizeDirectDownloadFileSelector(),
    private val clientIdProvider: () -> String = { PremiumizeConfig.CLIENT_ID },
) : DebridProviderApi {
    override val provider: DebridProvider = DebridProviders.Premiumize

    override suspend fun validateApiKey(apiKey: String): Boolean =
        PremiumizeApiClient.validateApiKey(apiKey)

    override suspend fun startDeviceAuthorization(appName: String): DebridDeviceAuthorization? {
        val clientId = premiumizeClientIdOrThrow()
        val response = PremiumizeApiClient.startDeviceAuthorization(clientId = clientId)
        return premiumizeDeviceAuthorizationFromResponse(response, provider.id)
    }

    override suspend fun redeemDeviceAuthorization(deviceCode: String): DebridDeviceAuthorizationTokenResult {
        val clientId = premiumizeClientIdOrThrow()
        val normalized = deviceCode.trim()
        if (normalized.isBlank()) return DebridDeviceAuthorizationTokenResult.Failed(null)
        val response = PremiumizeApiClient.redeemDeviceAuthorization(
            clientId = clientId,
            deviceCode = normalized,
        )
        return premiumizeDeviceAuthorizationTokenResult(response)
    }

    override suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val source = DebridMagnetBuilder.fromClient(resolve)
            ?: stream.playableDirectUrl?.takeIf { it.isNotBlank() }
            ?: return DirectDebridResolveResult.Stale
        return resolvePremiumizeDirectDownload(
            apiKey = apiKey,
            source = source,
            resolve = resolve,
            season = season,
            episode = episode,
            fallbackFilename = stream.behaviorHints.filename,
            fallbackSize = stream.behaviorHints.videoSize,
            fileSelector = fileSelector,
        )
    }

    private fun premiumizeClientIdOrThrow(): String =
        clientIdProvider().trim().takeIf { it.isNotBlank() }
            ?: throw DebridConfigurationMissing()
}

private class RealDebridProviderApi(
    private val fileSelector: RealDebridFileSelector = RealDebridFileSelector(),
) : DebridProviderApi {
    override val provider: DebridProvider = DebridProviders.RealDebrid

    override suspend fun validateApiKey(apiKey: String): Boolean =
        RealDebridApiClient.validateApiKey(apiKey)

    override suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val magnet = DebridMagnetBuilder.fromClient(resolve)
            ?: return DirectDebridResolveResult.Stale

        return resolveProviderTorrent<String>(
            create = {
                val add = RealDebridApiClient.addMagnet(apiKey, magnet)
                TorrentCreation(add.body?.id?.takeIf { add.isSuccessful && it.isNotBlank() }, add.toFailureForAdd())
            },
            selectFile = { id ->
                val response = RealDebridApiClient.getTorrentInfo(apiKey, id)
                val files = response.body?.takeIf { response.isSuccessful }?.files.orEmpty()
                fileSelector.selectFile(files, resolve, season, episode)?.let { file ->
                    file.id?.let { DebridTorrentFile(it, file.displayName(), file.bytes) }
                }
            },
            download = { id, fileId ->
                requestSelectedDownload(
                    select = {
                        val response = RealDebridApiClient.selectFiles(apiKey, id, fileId.toString())
                        response.isSuccessful || response.status == 202
                    },
                    link = {
                        val response = RealDebridApiClient.getTorrentInfo(apiKey, id)
                        response.body?.takeIf { response.isSuccessful }?.let { downloadedLink(it.status, it.links) }
                    },
                    unrestrict = { link ->
                        val response = RealDebridApiClient.unrestrictLink(apiKey, link)
                        response.body?.takeIf { response.isSuccessful }?.let {
                            DebridDownload(it.download, it.filename, it.filesize)
                        }
                    },
                )
            },
            discard = { id -> RealDebridApiClient.deleteTorrent(apiKey, id) },
        )
    }
}

internal fun premiumizeDeviceAuthorizationFromResponse(
    response: DebridApiResponse<PremiumizeDeviceAuthorizationDto>,
    providerId: String,
): DebridDeviceAuthorization? {
    val data = response.body?.takeIf { response.isSuccessful } ?: return null
    val deviceCode = data.deviceCode?.takeIf { it.isNotBlank() } ?: return null
    val userCode = data.userCode?.takeIf { it.isNotBlank() } ?: return null
    val verificationUrl = data.verificationUri?.takeIf { it.isNotBlank() } ?: return null
    return DebridDeviceAuthorization(
        providerId = providerId,
        deviceCode = deviceCode,
        userCode = userCode,
        verificationUrl = verificationUrl,
        friendlyVerificationUrl = data.verificationUriComplete?.takeIf { it.isNotBlank() }
            ?: verificationUrl,
        intervalSeconds = data.interval?.coerceAtLeast(1) ?: 5,
        expiresAt = data.expiresIn?.takeIf { it > 0 }?.let { "${it}s" },
    )
}

internal fun torboxDeviceAuthorizationTokenResult(
    response: DebridApiResponse<TorboxEnvelopeDto<TorboxDeviceTokenDto>>,
): DebridDeviceAuthorizationTokenResult {
    val envelope = response.body
    val accessToken = envelope
        ?.takeIf { response.isSuccessful && it.success != false }
        ?.data
        ?.accessToken
        ?.takeIf { it.isNotBlank() }
    if (accessToken != null) {
        return DebridDeviceAuthorizationTokenResult.Authorized(accessToken)
    }
    val message = listOfNotNull(envelope?.error, envelope?.detail, response.rawBody)
        .joinToString(" ")
        .lowercase()
    return when {
        message.contains("pending") ||
            message.contains("not authorized") ||
            message.contains("not been used") ||
            message.contains("not used yet") ||
            message.contains("scan the code") ->
            DebridDeviceAuthorizationTokenResult.Pending
        message.contains("expired") ->
            DebridDeviceAuthorizationTokenResult.Expired
        response.status == 404 || response.status == 409 || response.status == 425 ->
            DebridDeviceAuthorizationTokenResult.Pending
        response.status == 410 ->
            DebridDeviceAuthorizationTokenResult.Expired
        else ->
            DebridDeviceAuthorizationTokenResult.Failed(envelope?.detail ?: envelope?.error)
    }
}

internal fun premiumizeDeviceAuthorizationTokenResult(
    response: DebridApiResponse<PremiumizeDeviceTokenDto>,
): DebridDeviceAuthorizationTokenResult {
    val body = response.body
    body?.accessToken?.takeIf { response.isSuccessful && it.isNotBlank() }?.let { accessToken ->
        return DebridDeviceAuthorizationTokenResult.Authorized(accessToken)
    }
    return when (body?.error?.lowercase()) {
        "authorization_pending", "slow_down" -> DebridDeviceAuthorizationTokenResult.Pending
        "invalid_grant", "expired_token" -> DebridDeviceAuthorizationTokenResult.Expired
        "access_denied" -> DebridDeviceAuthorizationTokenResult.Failed(body.errorDescription)
        else -> {
            if (response.status == 400 && body?.error.isNullOrBlank()) {
                DebridDeviceAuthorizationTokenResult.Pending
            } else {
                DebridDeviceAuthorizationTokenResult.Failed(body?.errorDescription ?: body?.error ?: response.rawBody)
            }
        }
    }
}

internal suspend fun resolvePremiumizeDirectDownload(
    apiKey: String,
    source: String,
    resolve: StreamClientResolve,
    season: Int?,
    episode: Int?,
    fallbackFilename: String? = null,
    fallbackSize: Long? = null,
    fileSelector: PremiumizeDirectDownloadFileSelector = PremiumizeDirectDownloadFileSelector(),
): DirectDebridResolveResult {
    val normalizedSource = source.trim().takeIf { it.isNotBlank() } ?: return DirectDebridResolveResult.Stale
    return try {
        val response = PremiumizeApiClient.directDownload(apiKey = apiKey, source = normalizedSource)
        if (!response.isSuccessful) {
            return when (response.status) {
                401, 403 -> DirectDebridResolveResult.Error
                else -> DirectDebridResolveResult.Stale
            }
        }
        val body = response.body ?: return DirectDebridResolveResult.Stale
        if (body.status.equals("error", ignoreCase = true)) {
            return directDownloadRejection(body.message, body.code)
        }
        val file = fileSelector.selectFile(
            files = body.content.orEmpty(),
            resolve = resolve,
            season = season,
            episode = episode,
        ) ?: return DirectDebridResolveResult.Stale
        val url = file.link?.takeIf { it.isNotBlank() } ?: return DirectDebridResolveResult.Stale
        DirectDebridResolveResult.Success(
            url = url,
            filename = file.displayName().takeIf { it.isNotBlank() } ?: fallbackFilename,
            videoSize = file.size ?: fallbackSize,
        )
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        DirectDebridResolveResult.Error
    }
}

private fun DebridApiResponse<TorboxEnvelopeDto<TorboxCreateTorrentDataDto>>.toFailureForCreate(): DirectDebridResolveResult =
    when (status) {
        401, 403 -> DirectDebridResolveResult.Error
        409 -> DirectDebridResolveResult.NotCached
        else -> DirectDebridResolveResult.Stale
    }

private fun DebridApiResponse<RealDebridAddTorrentDto>.toFailureForAdd(): DirectDebridResolveResult =
    when (status) {
        401, 403 -> DirectDebridResolveResult.Error
        else -> DirectDebridResolveResult.Stale
    }

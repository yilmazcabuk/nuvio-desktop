package com.nuvio.app.core.deeplink

import com.nuvio.app.core.tracking.ensureTrackingProvidersRegistered
import com.nuvio.app.features.player.infusePlaybackCallbacks
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter

internal val AppDeepLinkRepository = RouteAppUrls(
    playbackCallback = { infusePlaybackCallbacks.handleUrl(it) },
    trackingCallback = { url ->
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.handleAuthCallback(url)
    },
    parse = ::parseAppDeepLink,
)

fun handleAppUrl(url: String) = AppDeepLinkRepository.handleUrl(url)

fun buildMetaDeepLinkUrl(
    type: String,
    id: String,
): String = buildString {
    append("nuvio://meta?type=")
    append(type.trim().encodeURLParameter())
    append("&id=")
    append(id.trim().encodeURLParameter())
}

fun buildDownloadsDeepLinkUrl(): String = "nuvio://downloads"

internal fun parseAppDeepLink(url: String): AppDeepLink? {
    val parsed = runCatching { Url(url) }.getOrNull() ?: return null
    return routeDeepLink(url, parsed.protocol.name, parsed.host, parsed.pathSegments) { parsed.parameters[it] }
}

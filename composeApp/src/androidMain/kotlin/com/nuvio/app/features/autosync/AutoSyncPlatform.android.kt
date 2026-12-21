package com.nuvio.app.features.autosync

import com.nuvio.app.features.addons.AddonHttpClientProvider
import com.nuvio.app.features.player.PlayerPlaybackNetworking
import okhttp3.OkHttpClient

/**
 * Container index range requests: share PlayerPlaybackNetworking's warm connection pool,
 * dispatcher, IPv4-first DNS, HTTP/2 + HTTP/1.1 negotiation, and self-signed server fallback,
 * with tight per-request timeouts.
 */
internal fun containerIndexClientBuilder(): OkHttpClient.Builder =
    PlayerPlaybackNetworking.playbackHttpClient.newBuilder()

internal fun subtitleHttpClient(): OkHttpClient = AddonHttpClientProvider.get()

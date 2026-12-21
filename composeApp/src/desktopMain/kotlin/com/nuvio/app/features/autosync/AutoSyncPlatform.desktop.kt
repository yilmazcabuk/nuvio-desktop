package com.nuvio.app.features.autosync

import com.nuvio.app.features.addons.desktopHttpClient
import okhttp3.OkHttpClient

/** Dedicated client for container index range requests, kept apart from Nuvio's shared pool. */
internal fun containerIndexClientBuilder(): OkHttpClient.Builder = OkHttpClient.Builder()

internal fun subtitleHttpClient(): OkHttpClient = desktopHttpClient

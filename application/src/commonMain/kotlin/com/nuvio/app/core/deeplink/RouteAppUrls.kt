package com.nuvio.app.core.deeplink

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RouteAppUrls(
    private val trackingCallback: (String) -> Unit,
    private val parse: (String) -> AppDeepLink?,
) {
    private val pending = MutableStateFlow<AppDeepLink?>(null)
    val pendingDeepLink: StateFlow<AppDeepLink?> = pending.asStateFlow()

    fun handleUrl(url: String) {
        val normalized = url.trim()
        if (normalized.isBlank()) return
        trackingCallback(normalized)
        parse(normalized)?.let { pending.value = it }
    }

    fun markConsumed(deepLink: AppDeepLink) {
        pending.compareAndSet(deepLink, null)
    }
}

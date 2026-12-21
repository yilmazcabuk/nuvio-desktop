package com.nuvio.app.core.network

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.fromHttpToGmtDate
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.delay
import kotlin.random.Random

private fun httpDate(value: String): Long = value.fromHttpToGmtDate().timestamp

internal fun BackendRateLimitCoordinator(
    currentTimeMillis: () -> Long = { GMTDate().timestamp },
    pause: suspend (Long) -> Unit = { delay(it) },
): BackendCooldown = BackendCooldown(currentTimeMillis, ::httpDate, pause)

internal class BackendRateLimitPluginConfig {
    lateinit var coordinator: BackendCooldown
}

internal val BackendRateLimitPlugin = createClientPlugin(
    name = "BackendRateLimit",
    createConfiguration = ::BackendRateLimitPluginConfig,
) {
    val coordinator = pluginConfig.coordinator

    onRequest { _, _ ->
        coordinator.awaitPermission()
    }
    onResponse { response ->
        val retryAfterHeader = response.headers[HttpHeaders.RetryAfter]
        if (shouldApplyBackendCooldown(response.status.value, retryAfterHeader)) {
            coordinator.record(retryAfterHeader)
        }
    }
}

internal fun retryAfterDelayMillis(
    retryAfterHeader: String?,
    nowEpochMs: Long,
    fallbackDelayMs: Long = DefaultRetryDelayMs,
): Long = retryAfterDelay(retryAfterHeader, nowEpochMs, fallbackDelayMs, ::httpDate)

internal fun backendRetryDelayMillis(
    retryCount: Int,
    retryAfterHeader: String?,
    nowEpochMs: Long = GMTDate().timestamp,
    jitterMs: Long = Random.nextLong(MaximumJitterMs + 1L),
): Long = retryDelayWithJitter(retryCount, retryAfterHeader, nowEpochMs, jitterMs, ::httpDate)

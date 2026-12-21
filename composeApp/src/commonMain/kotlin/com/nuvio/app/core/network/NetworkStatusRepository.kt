package com.nuvio.app.core.network

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeoutOrNull

object NetworkStatusRepository {
    private const val REQUEST_TIMEOUT_MS = 4_500L
    private const val PUBLIC_PROBE_PRIMARY = "https://www.gstatic.com/generate_204"
    private const val PUBLIC_PROBE_FALLBACK = "https://cloudflare.com/cdn-cgi/trace"

    private val monitor = MonitorNetwork(CoroutineScope(SupervisorJob() + Dispatchers.Default), ::probes)
    val uiState = monitor.uiState

    fun ensureStarted() = monitor.ensureStarted()

    fun requestForegroundRefresh() = monitor.requestForegroundRefresh()

    fun requestRefresh(force: Boolean = false, confirmFailures: Boolean = false) =
        monitor.requestRefresh(force, confirmFailures)

    private fun probes(): NetworkProbes {
        val server = ServerConfigurationRepository.active.value
        val target = when {
            !server.isNuvioApi -> NetworkTarget.HostedService
            server.isPublicHost -> NetworkTarget.PublicServer
            else -> NetworkTarget.PrivateServer
        }
        return NetworkProbes(
            target = target,
            backend = {
                if (server.isNuvioApi) {
                    withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                        try {
                            NuvioApi.request("GET", "/v1/health", authenticated = false, server = server)
                            true
                        } catch (_: NuvioApiException) {
                            false
                        }
                    } == true
                } else {
                    SupabaseEndpointConfig.restEndpointUrls().any { url ->
                        probeReachable(url, headers = mapOf("apikey" to server.publishableKey))
                    }
                }
            },
            internet = ::probePublicInternet,
        )
    }

    private suspend fun probePublicInternet(): Boolean =
        probeReachable(PUBLIC_PROBE_PRIMARY) || probeReachable(PUBLIC_PROBE_FALLBACK)

    private suspend fun probeReachable(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Boolean {
        val response = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
            try {
                httpRequestRaw(
                    method = "GET",
                    url = url,
                    headers = headers,
                    body = "",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } ?: return false

        return response.status in 100..599
    }
}

package com.nuvio.app.features.trailer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

internal object TrailerExtractionPlatform {
    val diagnosticsEnabled: Boolean = System.getenv("NUVIO_TRAILER_DEBUG")
        ?.trim()
        ?.lowercase()
        .let { it == "1" || it == "true" || it == "yes" || it == "on" }

    val defaultHeaders: Map<String, String> = mapOf(
        "accept-language" to "en-US,en;q=0.9",
        "user-agent" to
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36",
    )

    // YouTube binds stream URLs to the address that requested them, and judges each address family
    // separately. libmpv follows the Windows resolver, which prefers IPv6 on dual-stack networks, while
    // the JVM prefers IPv4. Resolving in the same order keeps extraction and playback on one route.
    private val hasGlobalIpv6Address: Boolean by lazy {
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.asSequence() }
                .any { address ->
                    address is Inet6Address &&
                        !address.isLinkLocalAddress &&
                        !address.isSiteLocalAddress &&
                        !address.isLoopbackAddress &&
                        // Skip unique local addresses (fc00::/7), which have no internet route.
                        (address.address[0].toInt() and 0xFE) != 0xFC
                }
        }.getOrDefault(false)
    }

    private val playerAlignedDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = Dns.SYSTEM.lookup(hostname)
            return if (com.nuvio.app.isWindows && hasGlobalIpv6Address) {
                addresses.sortedBy { it !is Inet6Address }
            } else {
                addresses
            }
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(TRAILER_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TRAILER_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(TRAILER_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(playerAlignedDns)
        .build()

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(playerAlignedDns)
        .build()

    fun supportsSeparateVideo(candidate: StreamCandidate): Boolean =
        com.nuvio.app.isWindows || candidate.ext == "mp4"

    fun supportsSeparateAudio(candidate: StreamCandidate): Boolean =
        com.nuvio.app.isWindows || candidate.ext == "m4a"

    fun diagnostic(message: String) {
        if (diagnosticsEnabled) {
            println("[TrailerDebug] $message")
        }
    }

    fun describeUrl(url: String): String {
        val parsed = url.toHttpUrlOrNull()
        return "host=${parsed?.host ?: "unknown"} itag=${parsed?.queryParameter("itag") ?: "unknown"}"
    }

    suspend fun performRequest(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMillis: Long,
    ): TrailerRequestResponse = httpClient.requestTrailer(url, method, headers, body, timeoutMillis)

    suspend fun buildPlaybackSource(
        bestManifest: ManifestCandidate?,
        bestProgressive: StreamCandidate?,
        bestVideo: StreamCandidate?,
        bestAudio: StreamCandidate?,
    ): TrailerPlaybackSource? = withContext(Dispatchers.IO) {
        val bestCombinedIsManifest = preferTrailerManifest(bestManifest?.height, bestProgressive?.height)
        val preferManifestPlayback = bestManifest != null &&
            (bestVideo == null || (bestManifest.height >= bestVideo.height && !com.nuvio.app.isWindows))
        val combinedUrl = if (bestCombinedIsManifest) {
            bestManifest?.manifestUrl
        } else {
            bestProgressive?.url
        }

        val separatedVideoUrl = if (preferManifestPlayback) {
            null
        } else {
            bestVideo?.url?.let { resolveReachableUrlOrNull(it) }
        }
        if (!preferManifestPlayback && bestVideo != null && separatedVideoUrl == null) {
            diagnostic("blocked stage=video_probe candidate=${bestVideo.diagnosticSummary()}")
        }
        val separatedAudioUrl = if (!separatedVideoUrl.isNullOrBlank()) {
            bestAudio?.url?.let { resolveReachableUrlOrNull(it) }
        } else {
            null
        }
        if (separatedVideoUrl != null && bestAudio != null && separatedAudioUrl == null) {
            diagnostic("blocked stage=audio_probe candidate=${bestAudio.diagnosticSummary()}")
        }
        val useSeparatedStreams = separatedVideoUrl != null && separatedAudioUrl != null
        val combinedCandidateUrl = if (!useSeparatedStreams) {
            combinedUrl?.let { resolveReachableUrlOrNull(it) }
        } else {
            null
        }
        val videoUrl = if (useSeparatedStreams) separatedVideoUrl else combinedCandidateUrl ?: separatedVideoUrl
        if (videoUrl == null) {
            diagnostic("blocked stage=source reason=no_reachable_video")
            return@withContext null
        }
        val audioUrl = separatedAudioUrl.takeIf { useSeparatedStreams }
        val mode = when {
            useSeparatedStreams -> "adaptive_separate"
            combinedCandidateUrl != null && bestCombinedIsManifest -> "hls"
            combinedCandidateUrl != null -> "combined_fallback"
            else -> "adaptive_video_only"
        }
        val videoSummary = when {
            useSeparatedStreams -> bestVideo.diagnosticSummary()
            combinedCandidateUrl != null && bestCombinedIsManifest -> bestManifest.diagnosticSummary()
            combinedCandidateUrl != null -> bestProgressive.diagnosticSummary()
            else -> bestVideo.diagnosticSummary()
        }
        diagnostic(
            "selected mode=$mode video=[$videoSummary] audio=[${bestAudio.takeIf { useSeparatedStreams }.diagnosticSummary()}]",
        )
        diagnostic("source videoUrl=$videoUrl")
        diagnostic("source audioUrl=${audioUrl ?: "none"}")
        TrailerPlaybackSource(
            videoUrl = videoUrl,
            audioUrl = audioUrl,
        )
    }

    private suspend fun resolveReachableUrlOrNull(url: String): String? {
        if (!url.contains("googlevideo.com")) {
            diagnostic("probe skipped ${describeUrl(url)} reason=non_googlevideo")
            return url
        }
        val parsedUrl = url.toHttpUrlOrNull()
        if (parsedUrl == null) {
            diagnostic("probe failed host=unknown reason=invalid_url")
            return null
        }
        val servers = trailerServers(parsedUrl.queryParameter("mn"))
        val candidates = trailerProbeUrls(url, parsedUrl.host, servers) { host ->
            parsedUrl.newBuilder().host(host).build().toString()
        }.distinct()
        val selected = firstReachableTrailer(candidates, 4_000L, ::isUrlReachable)
        diagnostic(
            "probe ${if (selected != null) "ok" else "failed"} ${describeUrl(url)} candidates=${candidates.size}" +
                selected?.let { " selectedHost=${it.toHttpUrlOrNull()?.host ?: "unknown"}" }.orEmpty(),
        )
        return selected
    }

    private fun isUrlReachable(url: String): Boolean = runCatching {
        val parsedUrl = url.toHttpUrlOrNull()
        val sourceSize = parsedUrl?.queryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
        val ranges = sourceSize?.let { size ->
            listOf(
                0L to 65_535L.coerceAtMost(size - 1L),
                (size - 65_536L).coerceAtLeast(0L) to size - 1L,
            ).distinct()
        } ?: listOf(0L to 0L)

        ranges.all { (rangeStart, rangeEnd) ->
            val request = Request.Builder()
                .url(url)
                .headers(trailerHeaders(defaultHeaders))
                .header("Range", "bytes=$rangeStart-$rangeEnd")
                .get()
                .build()

            probeClient.newCall(request).execute().use { response ->
                val reachable = response.code == 206 ||
                    (sourceSize == null && rangeStart == 0L && response.code in 200..299)
                if (!reachable) {
                    diagnostic(
                        "probe range rejected ${describeUrl(url)} requested=$rangeStart-$rangeEnd status=${response.code}",
                    )
                }
                reachable
            }
        }
    }.getOrDefault(false)

}

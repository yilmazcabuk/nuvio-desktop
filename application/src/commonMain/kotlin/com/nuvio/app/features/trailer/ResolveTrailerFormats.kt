package com.nuvio.app.features.trailer

import kotlinx.coroutines.CancellationException

/** One failed client or manifest does not discard candidates from the others. */
suspend fun <C> resolveTrailerFormats(
    clients: List<C>,
    singleUrl: Boolean,
    preferredClient: String,
    load: suspend (C) -> TrailerFormats,
    variant: suspend (String) -> ManifestBestVariant?,
    supportsVideo: (StreamCandidate) -> Boolean,
    supportsAudio: (StreamCandidate) -> Boolean,
    build: suspend (TrailerCandidates) -> TrailerPlaybackSource?,
    clientFailed: (C, Throwable) -> Unit = { _, _ -> },
    manifestFailed: (String, Throwable) -> Unit = { _, _ -> },
    selected: (TrailerCandidates) -> Unit = {},
): TrailerPlaybackSource? {
    val progressive = mutableListOf<StreamCandidate>()
    val adaptiveVideo = mutableListOf<StreamCandidate>()
    val adaptiveAudio = mutableListOf<StreamCandidate>()
    val manifests = mutableListOf<TrailerFormats>()
    for (client in clients) {
        val formats = try {
            load(client)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            clientFailed(client, error)
            continue
        }
        if (!formats.manifestUrl.isNullOrBlank()) manifests += formats
        formats.progressive.mapNotNullTo(progressive) { it.candidate(formats.client, formats.priority, adaptive = false) }
        formats.adaptive.forEach { track ->
            val candidate = track.candidate(formats.client, formats.priority, adaptive = true) ?: return@forEach
            if (track.mimeType.contains("video/")) adaptiveVideo += candidate else adaptiveAudio += candidate
        }
    }
    if (manifests.isEmpty() && progressive.isEmpty() && adaptiveVideo.isEmpty() && adaptiveAudio.isEmpty()) return null

    var best: ManifestCandidate? = null
    for (formats in manifests) {
        val url = formats.manifestUrl ?: continue
        val track = try {
            variant(url) ?: continue
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            manifestFailed(formats.client, error)
            continue
        }
        if (best == null || track.height > best.height ||
            (track.height == best.height && track.bandwidth > best.bandwidth)
        ) {
            best = ManifestCandidate(formats.client, formats.priority, url, track.url, track.height, track.bandwidth)
        }
    }
    val combined = sortCandidates(progressive).firstOrNull()
    if (singleUrl) {
        best.singlePlaybackUrl()?.let { return TrailerPlaybackSource(videoUrl = it) }
        return build(TrailerCandidates(null, combined, null, null))
    }
    val candidates = TrailerCandidates(
        best,
        combined,
        pickBestForClient(adaptiveVideo.filter(supportsVideo), preferredClient),
        pickBestForClient(adaptiveAudio.filter(supportsAudio), preferredClient),
    )
    selected(candidates)
    return build(candidates)
}

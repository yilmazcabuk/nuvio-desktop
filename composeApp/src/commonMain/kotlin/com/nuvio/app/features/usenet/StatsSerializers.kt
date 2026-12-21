package com.nuvio.app.features.usenet

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class IndexerCountsRecord(
    /** Title searches that asked this indexer. */
    val searches: Int = 0,
    /** Searches it answered without a matching release. */
    val emptySearches: Int = 0,
    val failedSearches: Int = 0,
    /** Searches skipped because the indexer was paused by a limit. */
    val pausedSearches: Int = 0,
    /** Matching releases it returned. */
    val releases: Long = 0,
    /** HTTP requests sent to it: searches, further pages, capabilities and key checks. */
    val requests: Int = 0,
    val failedRequests: Int = 0,
    /** Requests refused for a limit: HTTP 429 or a spent quota. */
    val limitedRequests: Int = 0,
    /** Requests it answered, and their summed response time: the average is [responseMs] / [answered]. */
    val answered: Int = 0,
    val responseMs: Long = 0,
    /**
     * NZBs downloaded from it for an open that succeeded. One served from the NZB cache is not a
     * download, and neither is a failed open: a release that failed for good counts as [unavailable].
     */
    val grabs: Int = 0,
    /** Its releases that showed their first frame, and that failed for good. */
    val played: Int = 0,
    val unavailable: Int = 0,
)

internal object IndexerCountsSerializer : KSerializer<IndexerCounts> {
    private val record = IndexerCountsRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: IndexerCounts) = encoder.encodeSerializableValue(
        record, IndexerCountsRecord(
            searches = value.searches,
            emptySearches = value.emptySearches,
            failedSearches = value.failedSearches,
            pausedSearches = value.pausedSearches,
            releases = value.releases,
            requests = value.requests,
            failedRequests = value.failedRequests,
            limitedRequests = value.limitedRequests,
            answered = value.answered,
            responseMs = value.responseMs,
            grabs = value.grabs,
            played = value.played,
            unavailable = value.unavailable,
        ),
    )

    override fun deserialize(decoder: Decoder): IndexerCounts = decoder.decodeSerializableValue(record).let {
        IndexerCounts(
            searches = it.searches,
            emptySearches = it.emptySearches,
            failedSearches = it.failedSearches,
            pausedSearches = it.pausedSearches,
            releases = it.releases,
            requests = it.requests,
            failedRequests = it.failedRequests,
            limitedRequests = it.limitedRequests,
            answered = it.answered,
            responseMs = it.responseMs,
            grabs = it.grabs,
            played = it.played,
            unavailable = it.unavailable,
        )
    }
}

@Serializable
private data class ProviderCountsRecord(
    /** Engine sessions that used it, [failedOpens] included: opens the engine refused, such as for missing articles. */
    val sessions: Int = 0,
    val failedOpens: Int = 0,
    /** Articles it served, and their decoded size. */
    val articles: Long = 0,
    val bytes: Long = 0,
    /** Articles it was asked for and did not have. */
    val missing: Long = 0,
    /** Attempts that failed otherwise: connection, sign-in, quota or a broken-off transfer. */
    val errors: Long = 0,
    /** Summed time to first byte of the sessions that measured one: the average is [ttfbMs] / [ttfbSessions]. */
    val ttfbMs: Long = 0,
    val ttfbSessions: Int = 0,
)

internal object ProviderCountsSerializer : KSerializer<ProviderCounts> {
    private val record = ProviderCountsRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: ProviderCounts) = encoder.encodeSerializableValue(
        record, ProviderCountsRecord(
            sessions = value.sessions,
            failedOpens = value.failedOpens,
            articles = value.articles,
            bytes = value.bytes,
            missing = value.missing,
            errors = value.errors,
            ttfbMs = value.ttfbMs,
            ttfbSessions = value.ttfbSessions,
        ),
    )

    override fun deserialize(decoder: Decoder): ProviderCounts = decoder.decodeSerializableValue(record).let {
        ProviderCounts(
            sessions = it.sessions,
            failedOpens = it.failedOpens,
            articles = it.articles,
            bytes = it.bytes,
            missing = it.missing,
            errors = it.errors,
            ttfbMs = it.ttfbMs,
            ttfbSessions = it.ttfbSessions,
        )
    }
}

package com.nuvio.app.features.trakt

interface TraktIdentifierSet {
    val trakt: Int?
    val imdb: String?
    val tmdb: Int?
    val slug: String?
}

data class TraktIds(
    override val trakt: Int? = null,
    override val imdb: String? = null,
    override val tmdb: Int? = null,
    override val slug: String? = null,
) : TraktIdentifierSet

fun parseTraktIds(contentId: String?): TraktIds {
    if (contentId.isNullOrBlank()) return TraktIds()
    val raw = contentId.trim()

    if (raw.startsWith("tt")) {
        return TraktIds(imdb = raw.substringBefore(':'))
    }

    if (raw.startsWith("tmdb:", ignoreCase = true)) {
        return TraktIds(tmdb = raw.substringAfter(':').toIntOrNull())
    }

    if (raw.startsWith("trakt:", ignoreCase = true)) {
        return TraktIds(trakt = raw.substringAfter(':').toIntOrNull())
    }

    val numeric = raw.substringBefore(':').toIntOrNull()
    return if (numeric != null) {
        TraktIds(trakt = numeric)
    } else {
        TraktIds()
    }
}

fun normalizeTraktContentId(ids: TraktIdentifierSet?, fallback: String? = null): String {
    val imdb = ids?.imdb?.takeIf { it.isNotBlank() }
    if (!imdb.isNullOrBlank()) return imdb

    val tmdb = ids?.tmdb
    if (tmdb != null) return "tmdb:$tmdb"

    val trakt = ids?.trakt
    if (trakt != null) return "trakt:$trakt"

    return fallback?.takeIf { it.isNotBlank() } ?: ""
}

fun extractTraktYear(value: String?): Int? {
    if (value.isNullOrBlank()) return null
    return Regex("(\\d{4})").find(value)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

fun TraktIdentifierSet.hasAnyId(): Boolean =
    trakt != null || !imdb.isNullOrBlank() || tmdb != null || !slug.isNullOrBlank()

/**
 * Returns true if the given contentId uses a Trakt-compatible prefix
 * (IMDB, TMDB, or Trakt numeric). IDs from other sources (kitsu:, mal:,
 * anilist:, anidb:, tvdb:, etc.) are NOT Trakt-resolvable and should be
 * preserved locally rather than being discarded when absent from Trakt
 * remote responses.
 */
fun isTraktCompatibleId(contentId: String?): Boolean {
    if (contentId.isNullOrBlank()) return false
    val raw = contentId.trim()
    if (raw.startsWith("tt")) return true
    if (raw.startsWith("tmdb:", ignoreCase = true)) return true
    if (raw.startsWith("trakt:", ignoreCase = true)) return true
    // Pure numeric IDs are treated as Trakt IDs
    val beforeColon = raw.substringBefore(':')
    if (beforeColon.toIntOrNull() != null) return true
    return false
}

/**
 * If [contentId] is not Trakt-resolvable but [videoId] contains a valid
 * IMDB or TMDB prefix, extract and return the resolved ID from videoId.
 * This handles addons that wrap real IDs in non-standard content IDs
 * (e.g. contentId = "tun_tt7821582", videoId = "tt7821582:3:7").
 *
 * Returns the original [contentId] if it's already valid or if no
 * better ID can be extracted from [videoId].
 */
fun resolveEffectiveContentId(contentId: String, videoId: String?): String {
    val parsedContent = parseTraktIds(contentId)
    if (parsedContent.hasAnyId()) return contentId

    if (videoId.isNullOrBlank() || videoId == contentId) return contentId

    val parsedVideo = parseTraktIds(videoId)
    if (!parsedVideo.hasAnyId()) return contentId

    // Rebuild a canonical content ID from the resolved video IDs
    return when {
        !parsedVideo.imdb.isNullOrBlank() -> parsedVideo.imdb
        parsedVideo.tmdb != null -> "tmdb:${parsedVideo.tmdb}"
        parsedVideo.trakt != null -> parsedVideo.trakt.toString()
        else -> contentId
    }
}

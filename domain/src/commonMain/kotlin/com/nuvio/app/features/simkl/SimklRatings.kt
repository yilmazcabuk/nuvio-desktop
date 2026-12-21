package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingMediaKind
import com.nuvio.app.features.tracking.TrackingMediaReference

fun SimklSyncSnapshot.ratingEntry(media: TrackingMediaReference, preference: SimklAnimeIdPreference): SimklLibraryEntry? {
    val movie = media.kind == TrackingMediaKind.MOVIE ||
        media.catalog?.contentType?.lowercase() in setOf("movie", "film")
    val target = media.toSimklMedia()
    return entries.firstOrNull { entry ->
        entry.isMovieEntry() == movie && (
            media.catalog?.contentId?.let { entry.matchesContentId(it, preference) } == true ||
                entry.media?.matchesTarget(target) == true
            )
    }
}

fun SimklSyncSnapshot.withRating(
    media: TrackingMediaReference,
    rating: Int?,
    ratedAt: String?,
    preference: SimklAnimeIdPreference,
): SimklSyncSnapshot? {
    val entry = ratingEntry(media, preference) ?: return null
    return copy(
        entries = entries.map { candidate ->
            if (candidate === entry) {
                candidate.copy(userRating = rating, userRatedAt = ratedAt.takeIf { rating != null })
            } else {
                candidate
            }
        },
    )
}

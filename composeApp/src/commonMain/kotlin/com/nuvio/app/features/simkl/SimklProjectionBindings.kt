package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.tracking.TrackingSettingsRepository

private val currentPreference: SimklAnimeIdPreference
    get() = TrackingSettingsRepository.uiState.value.simklAnimeIdPreference

internal fun SimklSyncSnapshot.toSimklWatchedProjection() = toSimklWatchedProjection(currentPreference)
internal fun SimklSyncSnapshot.animeAlternateWatchedKeys() = animeAlternateWatchedKeys(currentPreference)
internal fun SimklSyncSnapshot.movieAlternateWatchedKeys() = movieAlternateWatchedKeys(currentPreference)
internal fun SimklSyncSnapshot.toSimklProgressEntries() = toSimklProgressEntries(currentPreference)
internal fun SimklSyncSnapshot.toSimklShowIdSiblings() = toSimklShowIdSiblings(currentPreference)

internal fun SimklSyncSnapshot.mediaReference(
    contentId: String,
    contentType: String,
    title: String? = null,
    releaseInfo: String? = null,
    season: Int? = null,
    episode: Int? = null,
    episodeTitle: String? = null,
    videoId: String? = null,
    posterUrl: String? = null,
) = mediaReference(
    contentId, contentType, title, releaseInfo, season, episode, episodeTitle, videoId, posterUrl, currentPreference,
)

internal fun SimklMedia.canonicalContentId() = canonicalContentId(currentPreference)

internal fun SimklPlaybackSession.toWatchProgressEntry(libraryEntries: List<SimklLibraryEntry> = emptyList()) =
    toWatchProgressEntry(libraryEntries, currentPreference)

internal fun SimklLibraryEntry.matchesContentId(contentId: String) = matchesContentId(contentId, currentPreference)

internal fun SimklSyncSnapshot.resolveCanonicalContentId(contentId: String) =
    resolveCanonicalContentId(contentId, currentPreference)

internal fun SimklSyncSnapshot.applyMutationReceipt(receipt: SimklMutationReceipt, committedAtEpochMs: Long) =
    applyMutationReceipt(receipt, committedAtEpochMs, currentPreference)

internal fun SimklSyncSnapshot.applyScrobbleResult(result: SimklScrobbleResult, committedAtEpochMs: Long) =
    applyScrobbleResult(result, committedAtEpochMs, currentPreference)

internal fun SimklSyncSnapshot.toSimklLibraryProjection() = toSimklLibraryProjection(currentPreference)
internal fun SimklSyncSnapshot.libraryMembershipLookup() = libraryMembershipLookup(currentPreference)

internal fun SimklSyncSnapshot.ratingEntry(media: TrackingMediaReference) = ratingEntry(media, currentPreference)
internal fun SimklSyncSnapshot.withRating(media: TrackingMediaReference, rating: Int?, ratedAt: String?) =
    withRating(media, rating, ratedAt, currentPreference)

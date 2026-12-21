package com.nuvio.app.features.trakt

import com.nuvio.app.features.tracking.TrackingMediaKind
import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.tracking.TrackingScrobbleAction
import com.nuvio.app.features.tracking.TrackingScrobbleEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

data class TraktScrobbleResponse(val status: Int, val statusText: String = "")

fun interface TraktScrobbleTransport {
    fun prepare(action: String, item: TraktScrobbleItem, progress: Float): suspend () -> TraktScrobbleResponse
}

class SendTraktScrobble(
    private val activeProfileId: () -> Int,
    private val authorize: suspend () -> TraktScrobbleTransport?,
    private val resolveEpisode: suspend (TraktEpisodeMappingInput) -> EpisodeMappingEntry?,
    private val now: () -> Long,
    private val refresh: suspend () -> Unit,
    private val warn: (String, Throwable?) -> Unit,
) {
    private var lastScrobbleStamp: TraktScrobbleStamp? = null
    private val maxStopRetries = 2
    private val retryDelayMs = 1_500L
    private val serverOverloadedRetryDelayMs = 5_000L

    suspend fun scrobble(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
    ) {
        val item = buildItem(event.media) ?: return
        sendScrobble(
            profileId = profileId,
            action = action.wireValue,
            item = item,
            progressPercent = event.progressPercent.toFloat(),
        )
    }

    suspend fun scrobbleStart(profileId: Int, item: TraktScrobbleItem, progressPercent: Float) {
        sendScrobble(profileId = profileId, action = "start", item = item, progressPercent = progressPercent)
    }

    suspend fun scrobbleStop(profileId: Int, item: TraktScrobbleItem, progressPercent: Float) {
        sendScrobble(profileId = profileId, action = "stop", item = item, progressPercent = progressPercent)
    }

    suspend fun buildItem(
        contentType: String,
        parentMetaId: String,
        videoId: String?,
        title: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
        episodeTitle: String?,
        releaseInfo: String? = null,
    ): TraktScrobbleItem? {
        val normalizedType = contentType.trim().lowercase()

        // Never send a title-only request. Some addons supply a valid ID only in videoId.
        val ids = traktScrobbleIds(parentMetaId, videoId) ?: return null
        val parsedYear = extractTraktYear(releaseInfo)

        return if (
            normalizedType in listOf("series", "tv", "show", "tvshow") &&
            seasonNumber != null &&
            episodeNumber != null
        ) {
            val mappedEpisode = resolveEpisode(
                TraktEpisodeMappingInput(parentMetaId, contentType, videoId, seasonNumber, episodeNumber, episodeTitle),
            )
            TraktScrobbleItem.Episode(
                showTitle = title,
                showYear = parsedYear,
                showIds = ids,
                season = mappedEpisode?.season ?: seasonNumber,
                number = mappedEpisode?.episode ?: episodeNumber,
                episodeTitle = episodeTitle,
            )
        } else {
            TraktScrobbleItem.Movie(
                title = title,
                year = parsedYear,
                ids = ids,
            )
        }
    }

    private suspend fun buildItem(media: TrackingMediaReference): TraktScrobbleItem? {
        val ids = media.traktScrobbleIds() ?: return null
        if (media.kind == TrackingMediaKind.MOVIE) {
            return TraktScrobbleItem.Movie(
                title = media.title,
                year = media.year,
                ids = ids,
            )
        }

        val mappingInput = media.toTraktEpisodeMappingInput() ?: return null
        val mappedEpisode = resolveEpisode(mappingInput)
        return TraktScrobbleItem.Episode(
            showTitle = media.title,
            showYear = media.year,
            showIds = ids,
            season = mappedEpisode?.season ?: mappingInput.season,
            number = mappedEpisode?.episode ?: mappingInput.episode,
            episodeTitle = mappingInput.episodeTitle,
        )
    }

    private suspend fun sendScrobble(
        profileId: Int,
        action: String,
        item: TraktScrobbleItem,
        progressPercent: Float,
    ) {
        if (activeProfileId() != profileId) return
        val transport = authorize() ?: return
        if (activeProfileId() != profileId) return
        val clampedProgress = progressPercent.coerceIn(0f, 100f)
        if (lastScrobbleStamp?.suppresses(profileId, action, item.itemKey, clampedProgress, now()) == true) return
        val post = transport.prepare(action, item, clampedProgress)
        val attempts = if (action == "stop") maxStopRetries + 1 else 1
        var wasSent = false
        for (attempt in 1..attempts) {
            val response = runCatching { post() }.onFailure { error ->
                if (error is CancellationException) throw error
                warn("Trakt scrobble $action transport failure on attempt $attempt/$attempts", error)
            }.getOrNull()

            if (response == null) {
                if (attempt < attempts) {
                    delay(retryDelayMs * attempt)
                    continue
                }
                return
            }

            if (response.status in 200..299 || response.status == 409) {
                wasSent = true
                break
            }

            if (response.status in 500..599 && attempt < attempts) {
                val delayMs = if (response.status in 502..504) serverOverloadedRetryDelayMs else retryDelayMs * attempt
                delay(delayMs)
                continue
            }
            warn(
                "Failed Trakt scrobble $action: HTTP ${response.status} ${response.statusText.ifBlank { "<no-status-text>" }}",
                null,
            )
            return
        }

        if (!wasSent) return

        lastScrobbleStamp = TraktScrobbleStamp(
            profileId = profileId,
            action = action,
            itemKey = item.itemKey,
            progress = clampedProgress,
            timestampMs = now(),
        )

        if (action == "stop") {
            runCatching { refresh() }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    warn("Failed to refresh Trakt progress after stop: ${error.message}", null)
                }
        }
    }
}

package com.nuvio.app.features.trakt

import com.nuvio.app.features.tracking.TrackingMediaReference
import kotlin.math.abs

sealed interface TraktScrobbleItem {
    val itemKey: String

    data class Movie(
        val title: String?,
        val year: Int?,
        val ids: TraktIdentifierSet,
    ) : TraktScrobbleItem {
        override val itemKey: String =
            "movie:${ids.imdb ?: ids.tmdb ?: ids.trakt ?: title.orEmpty()}:${year ?: 0}"
    }

    data class Episode(
        val showTitle: String?,
        val showYear: Int?,
        val showIds: TraktIdentifierSet,
        val season: Int,
        val number: Int,
        val episodeTitle: String?,
    ) : TraktScrobbleItem {
        override val itemKey: String =
            "episode:${showIds.imdb ?: showIds.tmdb ?: showIds.trakt ?: showTitle.orEmpty()}:$season:$number"
    }
}

data class TraktEpisodeMappingInput(
    val contentId: String,
    val contentType: String,
    val videoId: String?,
    val season: Int,
    val episode: Int,
    val episodeTitle: String?,
)

fun TrackingMediaReference.toTraktEpisodeMappingInput(): TraktEpisodeMappingInput? {
    val episodeReference = episode ?: return null
    val season = episodeReference.season ?: return null
    val contentId = catalog?.contentId?.takeIf(String::isNotBlank)
        ?: ids.imdb?.takeIf(String::isNotBlank)
        ?: ids.tmdb?.let { value -> "tmdb:$value" }
        ?: ids.trakt?.let { value -> "trakt:$value" }
        ?: return null
    return TraktEpisodeMappingInput(
        contentId = contentId,
        contentType = catalog?.contentType?.takeIf(String::isNotBlank) ?: "series",
        videoId = catalog?.videoId?.takeIf(String::isNotBlank),
        season = season,
        episode = episodeReference.number,
        episodeTitle = episodeReference.title,
    )
}

data class TraktScrobbleStamp(
    val profileId: Int,
    val action: String,
    val itemKey: String,
    val progress: Float,
    val timestampMs: Long,
) {
    fun suppresses(profileId: Int, action: String, itemKey: String, progress: Float, now: Long): Boolean =
        this.profileId == profileId && this.action == action && this.itemKey == itemKey &&
            now - timestampMs < 8_000L && abs(this.progress - progress) <= 1.5f
}

fun TrackingMediaReference.traktScrobbleIds(): TraktIds? = TraktIds(
    trakt = ids.trakt?.toTraktIntOrNull(),
    imdb = ids.imdb?.takeIf(String::isNotBlank),
    tmdb = ids.tmdb?.toTraktIntOrNull(),
).takeIf { it.hasAnyId() }

fun traktScrobbleIds(parentMetaId: String, videoId: String?): TraktIds? =
    parseTraktIds(parentMetaId).takeIf { it.hasAnyId() }
        ?: parseTraktIds(videoId).takeIf { it.hasAnyId() }

private fun Long.toTraktIntOrNull(): Int? = takeIf { value -> value in 1L..Int.MAX_VALUE.toLong() }?.toInt()

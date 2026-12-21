package com.nuvio.app.features.details

fun normalizeMoreLikeThisType(value: String?): String? =
    when (value?.trim()?.lowercase()) {
        "movie", "film" -> "movie"
        "series", "show", "tv", "tvshow" -> "series"
        else -> null
    }

fun MetaDetails.withSeriesEpisodes(series: MetaDetails): MetaDetails =
    copy(
        type = "series",
        name = this.name.ifBlank { series.name },
        poster = this.poster?.takeIf { it.isNotBlank() } ?: series.poster,
        background = this.background?.takeIf { it.isNotBlank() } ?: series.background,
        logo = this.logo?.takeIf { it.isNotBlank() } ?: series.logo,
        description = this.description?.takeIf { it.isNotBlank() } ?: series.description,
        imdbId = this.imdbId?.takeIf { it.isNotBlank() } ?: series.imdbId,
        defaultVideoId = this.defaultVideoId?.takeIf { it.isNotBlank() } ?: series.defaultVideoId,
        videos = series.videos,
        seasonPosters = series.seasonPosters + this.seasonPosters,
        hasScheduledVideos = this.hasScheduledVideos || series.hasScheduledVideos,
    )

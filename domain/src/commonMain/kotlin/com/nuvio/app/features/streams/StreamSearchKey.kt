package com.nuvio.app.features.streams

/** One source search: the same title, episode and source setup for the same profile. */
data class StreamSearchKey(
    val profileId: Int,
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val sourceConfiguration: String,
)

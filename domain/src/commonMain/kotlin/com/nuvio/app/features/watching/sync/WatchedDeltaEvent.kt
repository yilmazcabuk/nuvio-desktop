package com.nuvio.app.features.watching.sync

data class WatchedDeltaEvent(
    override val eventId: Long,
    val operation: String,
    val contentId: String,
    val contentType: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val watchedAt: Long,
) : HistoryDelta

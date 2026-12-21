package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingListStatus

enum class SimklListStatus(val apiValue: String) {
    WATCHING("watching"),
    PLAN_TO_WATCH("plantowatch"),
    ON_HOLD("hold"),
    COMPLETED("completed"),
    DROPPED("dropped"),
}

const val SIMKL_STATUS_SELECTION_GROUP = "simkl:status"

data class SimklLibraryStatusDefinition(
    val status: SimklListStatus,
    val key: String,
    val title: String,
    val trackingStatus: TrackingListStatus,
    val supportedContentTypes: Set<String>,
    val isMembershipDestination: Boolean = true,
)

val simklLibraryStatusDefinitions = listOf(
    SimklLibraryStatusDefinition(
        status = SimklListStatus.WATCHING,
        key = "simkl:status:watching",
        title = "Watching",
        trackingStatus = TrackingListStatus.WATCHING,
        supportedContentTypes = setOf("series", "anime"),
    ),
    SimklLibraryStatusDefinition(
        status = SimklListStatus.PLAN_TO_WATCH,
        key = "simkl:status:plantowatch",
        title = "Plan to Watch",
        trackingStatus = TrackingListStatus.PLAN_TO_WATCH,
        supportedContentTypes = setOf("movie", "series", "anime"),
    ),
    SimklLibraryStatusDefinition(
        status = SimklListStatus.ON_HOLD,
        key = "simkl:status:hold",
        title = "On Hold",
        trackingStatus = TrackingListStatus.ON_HOLD,
        supportedContentTypes = setOf("series", "anime"),
    ),
    SimklLibraryStatusDefinition(
        status = SimklListStatus.COMPLETED,
        key = "simkl:status:completed",
        title = "Completed",
        trackingStatus = TrackingListStatus.COMPLETED,
        supportedContentTypes = setOf("movie", "series", "anime"),
        isMembershipDestination = false,
    ),
    SimklLibraryStatusDefinition(
        status = SimklListStatus.DROPPED,
        key = "simkl:status:dropped",
        title = "Dropped",
        trackingStatus = TrackingListStatus.DROPPED,
        supportedContentTypes = setOf("movie", "series", "anime"),
    ),
)

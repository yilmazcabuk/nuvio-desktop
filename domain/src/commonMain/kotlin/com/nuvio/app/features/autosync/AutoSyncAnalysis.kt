package com.nuvio.app.features.autosync

enum class AutoSyncAnalysisOutcome {
    SUBTITLE_UNAVAILABLE,
    NO_SUBTITLE_TRACKS,
    NO_USABLE_REFERENCE,

    /** The selected subtitle clearly fits none of the video's references: it is out of sync with it. */
    NO_FIT,

    /** No confident match, but nothing shows that the selected subtitle does not fit. */
    INCONCLUSIVE,
}

data class AutoSyncResolvedTimeline(
    val subtitleUrl: String,
    val subtitleHeaders: Map<String, String>,
    val subtitleBody: String?,
    val timeline: AutoSyncTimelineRetimeResult,
)

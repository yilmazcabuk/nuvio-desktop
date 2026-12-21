package com.nuvio.app.features.autosync

enum class AutoSyncState { IN_PROGRESS, SYNCED, NOT_NEEDED, NO_FIT, NO_REFERENCE, FAILED }

fun AutoSyncAnalysisOutcome?.toFailureState(): AutoSyncState =
    when (this) {
        AutoSyncAnalysisOutcome.NO_FIT -> AutoSyncState.NO_FIT
        AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS,
        AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE,
        -> AutoSyncState.NO_REFERENCE
        AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE,
        AutoSyncAnalysisOutcome.INCONCLUSIVE,
        null,
        -> AutoSyncState.FAILED
    }

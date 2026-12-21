package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.watching.sync.ProgressDeltaEvent

data class WatchProgressDeltaApplyResult(
    val appliedUpserts: Int,
    val appliedDeletes: Int,
    val preservedLocalItems: Boolean,
    val changed: Boolean,
)

fun applyWatchProgressDeltaEvents(
    events: Collection<ProgressDeltaEvent>,
    localEntry: (String) -> WatchProgressEntry?,
    isDirty: (String) -> Boolean,
    upsertLocalEntry: (WatchProgressEntry) -> Unit,
    removeLocalEntry: (String) -> WatchProgressEntry?,
    clearProgressDirty: (String) -> Unit,
): WatchProgressDeltaApplyResult {
    var changed = false
    var appliedUpserts = 0
    var appliedDeletes = 0
    var preservedLocalItems = false
    latestProgressChanges(events).forEach { (progressKey, event) ->
        val current = localEntry(progressKey)
        val decision = decideWatchProgressDeltaEvent(
            current = current,
            event = event,
            isLocalDirty = isDirty(progressKey),
        )
        when (decision.type) {
            WatchProgressDeltaDecisionType.UPSERT -> {
                upsertLocalEntry(requireNotNull(decision.updatedEntry))
                changed = true
                appliedUpserts += 1
            }
            WatchProgressDeltaDecisionType.DELETE -> {
                if (removeLocalEntry(progressKey) != null) {
                    changed = true
                    appliedDeletes += 1
                }
            }
            WatchProgressDeltaDecisionType.PRESERVE_LOCAL -> {
                preservedLocalItems = true
            }
            WatchProgressDeltaDecisionType.IGNORE -> Unit
        }
        if (decision.clearsDirtyProgress) {
            clearProgressDirty(progressKey)
        }
    }
    return WatchProgressDeltaApplyResult(
        appliedUpserts = appliedUpserts,
        appliedDeletes = appliedDeletes,
        preservedLocalItems = preservedLocalItems,
        changed = changed,
    )
}

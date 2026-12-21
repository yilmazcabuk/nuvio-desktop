package com.nuvio.app.features.watchprogress

/**
 * Stable storage/sync identity for a progress row.
 *
 * The video ID identifies the playable video and is not unique
 * across metadata aliases. The server's progress key identifies the logical
 * row and must therefore be used for snapshot merges and delta deletes.
 */
fun buildWatchProgressKey(
    contentId: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
): String =
    if (seasonNumber != null && episodeNumber != null) {
        "${contentId}_s${seasonNumber}e${episodeNumber}"
    } else {
        contentId
    }

enum class WatchProgressDeltaDecisionType {
    UPSERT,
    DELETE,
    PRESERVE_LOCAL,
    IGNORE,
}

data class WatchProgressDeltaDecision<T>(
    val type: WatchProgressDeltaDecisionType,
    val updatedEntry: T? = null,
    val clearsDirtyProgress: Boolean = false,
)

fun <T : Any> decideProgressDelta(
    current: T?,
    operation: String,
    isLocalDirty: Boolean,
    decodeUpsert: () -> T?,
    isFresher: (T, T) -> Boolean,
): WatchProgressDeltaDecision<T> {
    val ignore = WatchProgressDeltaDecision<T>(WatchProgressDeltaDecisionType.IGNORE)
    val preserve = WatchProgressDeltaDecision<T>(WatchProgressDeltaDecisionType.PRESERVE_LOCAL)
    return when (operation.lowercase()) {
        "upsert" -> {
            val updated = decodeUpsert() ?: return ignore
            when {
                current != null && isLocalDirty && isFresher(current, updated) -> preserve
                current == updated -> ignore.copy(clearsDirtyProgress = true)
                else -> WatchProgressDeltaDecision(WatchProgressDeltaDecisionType.UPSERT, updated, true)
            }
        }
        "delete" -> when {
            current == null -> ignore
            isLocalDirty -> preserve
            else -> WatchProgressDeltaDecision(WatchProgressDeltaDecisionType.DELETE, clearsDirtyProgress = true)
        }
        else -> ignore
    }
}

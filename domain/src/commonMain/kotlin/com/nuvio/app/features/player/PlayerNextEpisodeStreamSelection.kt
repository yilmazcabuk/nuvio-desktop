package com.nuvio.app.features.player

import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.AddonStreamGroup

data class NextEpisodeStreams(
    val groups: List<AddonStreamGroup>,
    val isAnyLoading: Boolean = false,
) {
    val streams: List<StreamItem> get() = groups.flatMap { it.streams }
    val loading: Boolean get() = isAnyLoading || groups.any { it.isLoading }
}

sealed interface NextEpisodeStreamSelectionDecision {
    data class Selected(val stream: StreamItem) : NextEpisodeStreamSelectionDecision
    data object Waiting : NextEpisodeStreamSelectionDecision
    data object ManualSelection : NextEpisodeStreamSelectionDecision
}

class NextEpisodeStreamSelectionCoordinator(
    private val selectAfterDelay: (List<StreamItem>) -> StreamItem?,
    private val selectPreferred: (List<StreamItem>) -> StreamItem?,
) {
    private var selectionDelayElapsed = false

    fun onStreamsChanged(state: NextEpisodeStreams): NextEpisodeStreamSelectionDecision = decide(state)

    fun onSelectionDelayElapsed(state: NextEpisodeStreams): NextEpisodeStreamSelectionDecision {
        selectionDelayElapsed = true
        return decide(state)
    }

    private fun decide(state: NextEpisodeStreams): NextEpisodeStreamSelectionDecision {
        val streams = state.streams
        val isLoading = state.loading
        val selected = if (selectionDelayElapsed || !isLoading) {
            selectAfterDelay(streams)
        } else {
            selectPreferred(streams)
        }
        return when {
            selected != null -> NextEpisodeStreamSelectionDecision.Selected(selected)
            isLoading -> NextEpisodeStreamSelectionDecision.Waiting
            else -> NextEpisodeStreamSelectionDecision.ManualSelection
        }
    }
}

package com.nuvio.app.features.simkl

data class SimklSyncUiState(
    val snapshot: SimklSyncSnapshot = SimklSyncSnapshot(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
    val projectionVersion: Long = 0L,
)

package com.nuvio.app.features.home

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeReadinessTest {
    @Test
    fun cachedContentOpensHomeWhileOtherSourcesLoad() {
        val loading = HomeUiState(isLoading = true)
        assertFalse(loading.readyForDisplay(false, false, false, true, false))
        assertTrue(loading.readyForDisplay(true, false, false, true, false))
        assertTrue(loading.readyForDisplay(false, true, false, true, false))
        assertTrue(loading.readyForDisplay(false, false, true, true, false))
    }

    @Test
    fun terminalEmptyOrErrorStateDoesNotWaitForTheStartupTimeout() {
        val idle = HomeUiState()
        assertFalse(idle.readyForDisplay(false, false, false, false, false))
        assertFalse(idle.readyForDisplay(false, false, false, true, true))
        assertTrue(idle.readyForDisplay(false, false, false, false, true))
        val empty = HomeUiState(hasCatalogResult = true)
        assertTrue(empty.readyForDisplay(false, false, false, false, false))
        val failed = empty.copy(errorMessage = "offline")
        assertTrue(failed.readyForDisplay(false, false, false, false, false))
    }
}

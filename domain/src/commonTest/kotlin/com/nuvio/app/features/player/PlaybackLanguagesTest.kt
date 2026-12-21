package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackLanguagesTest {
    @Test
    fun prefersTheLongestLanguageNameInATrackTitle() {
        assertEquals("vi", normalizeLanguageCode("Lao Vietnamese"))
        assertEquals("vi", normalizeLanguageCode("Vietnamese Lao"))
    }

    @Test
    fun breaksTiesBetweenEqualLengthNamesByDeclarationOrder() {
        assertEquals("nl", normalizeLanguageCode("Hindi Dutch"))
        assertEquals("nl", normalizeLanguageCode("Dutch Hindi"))
    }
}

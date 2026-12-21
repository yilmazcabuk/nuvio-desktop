package com.nuvio.app.core.deeplink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RouteAppUrlsTest {
    @Test
    fun playbackHasPriorityAndConsumingAnOlderLinkCannotEraseANewerLink() {
        val tracked = mutableListOf<String>()
        val router = RouteAppUrls({ it == "playback" }, { tracked += it }) {
            if (it == "downloads") AppDeepLink.Downloads else AppDeepLink.Party("ABC123")
        }
        router.handleUrl(" playback ")
        assertNull(router.pendingDeepLink.value)
        router.handleUrl("downloads")
        router.handleUrl("party")
        router.markConsumed(AppDeepLink.Downloads)
        assertEquals(AppDeepLink.Party("ABC123"), router.pendingDeepLink.value)
        assertEquals(listOf("downloads", "party"), tracked)
    }
}

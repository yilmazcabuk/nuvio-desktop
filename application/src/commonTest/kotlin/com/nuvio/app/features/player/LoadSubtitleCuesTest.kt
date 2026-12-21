package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class LoadSubtitleCuesTest {
    @Test
    fun offlineAndCachedRequestsSkipLoadingAndCancellationPropagates() = runTest {
        val loader = LoadSubtitleCues(
            fetch = { _, _ -> throw CancellationException() },
            parse = { _, _ -> error("unexpected") },
        )
        assertFalse(loader.shouldLoad(true, emptyList(), offline = true))
        assertFalse(loader.shouldLoad(false, listOf(SubtitleSyncCue(0, text = "Hello")), offline = false))
        assertFailsWith<CancellationException> { loader.load("url", emptyMap()) }
    }

    @Test
    fun parserReceivesFetchedContentAndOriginalUrl() = runTest {
        val loader = LoadSubtitleCues(
            fetch = { _, headers -> headers.getValue("source") },
            parse = { body, url -> listOf(SubtitleSyncCue(0, text = "$body $url")) },
        )
        val result = loader.load("file.vtt", mapOf("source" to "text"))
        assertEquals("text file.vtt", result.getOrThrow().single().text)
    }
}

package com.nuvio.app.features.trailer

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class ResolveTrailerTest {
    @Test
    fun onlyCachesSuccessfulResultsForTenMinutes() = runTest {
        var calls = 0
        val time = TestTimeSource()
        val resolve = ResolveTrailer(time, extract = {
            calls++
            if (calls == 1) null else TrailerPlaybackSource("source-$calls")
        })
        assertNull(resolve(""))
        assertNull(resolve("url"))
        assertEquals("source-2", resolve("url")?.videoUrl)
        time += 9.minutes
        assertEquals("source-2", resolve("url")?.videoUrl)
        time += 1.minutes
        assertEquals("source-3", resolve("url")?.videoUrl)
    }
}

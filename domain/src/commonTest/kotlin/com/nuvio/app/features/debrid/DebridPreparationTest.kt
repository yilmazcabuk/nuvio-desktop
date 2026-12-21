package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamClientResolve
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals

class DebridPreparationTest {
    @Test fun selectionPrecedesRegexAndDuplicateSourcesOnlyConsumeOneSlot() {
        fun candidate(name: String) = StreamItem(
            name = name, addonId = "addon:test", addonName = "Test",
            clientResolve = StreamClientResolve(type = "debrid", infoHash = name, service = "torbox", isCached = true),
        )
        val exact = candidate("720p")
        val regex = candidate("2160p")
        val result = DebridPreparation.prioritizeCandidates(
            listOf(candidate("1080p"), regex, regex.copy(title = "repeat"), exact),
            3, StreamAutoPlayMode.REGEX_MATCH, "2160p",
        ) { exact }
        assertEquals(listOf(exact, regex, candidate("1080p")), result)
    }
}

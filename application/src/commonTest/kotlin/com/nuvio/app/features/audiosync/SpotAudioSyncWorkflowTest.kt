package com.nuvio.app.features.audiosync

import com.nuvio.app.features.audiosync.asr.SpeechRecognitionRuntime
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpotAudioSyncWorkflowTest {
    @Test
    fun ignoresLookupForPreviousContentAndRejectsInsufficientDialogue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val lock = object : AudioSyncLock {
            override fun <T> withLock(action: () -> T): T = action()
        }
        val statuses = mutableListOf<AudioSyncStatus>()
        val logs = mutableListOf<String>()
        val requests = mutableListOf<String>()
        val engine = SpotAudioSyncEngine(
            reader = object : AudioSyncSpotReader {
                override fun isUnmetered() = true
                override fun read(request: AudioSyncSpotRequest, sink: AudioSyncSpotSink): AudioSyncSpotResult =
                    error("Short tracks should not trigger sampling")
            },
            recognizers = null,
            log = { logs.add(it) },
            onStatus = { statuses.add(it) },
            runtime = SpotSyncRuntime(
                speech = SpeechRecognitionRuntime({ lock }, { 0L }, { error("No speech expected") }),
                cpu = dispatcher,
                io = dispatcher,
                weights = { error("No speech expected") },
                modelDownloaded = { false },
                iso3Language = { _, _ -> null },
                fallback = { _, id ->
                    requests.add(id)
                    if (id == "old") delay(500)
                    emptyList()
                },
            ),
            downloadSubtitle = { error("No candidates") },
        )
        try {
            engine.setContent("movie", "old")
            testScheduler.runCurrent()
            engine.setContent("movie", "new")
            engine.setContent("movie", "new")
            engine.startSession("a", emptyList())
            testScheduler.advanceUntilIdle()
            assertEquals(listOf("old", "new"), requests)
            assertTrue(logs.any { it.contains("for new found") })
            assertTrue(logs.none { it.contains("for old found") })
            assertEquals(listOf<AudioSyncStatus>(AudioSyncStatus.Failed), statuses)
        } finally {
            engine.release()
        }
    }
}

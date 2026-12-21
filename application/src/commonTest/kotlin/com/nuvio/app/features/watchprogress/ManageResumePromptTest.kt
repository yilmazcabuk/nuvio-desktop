package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.sync.TransitionLock
import com.nuvio.app.features.shuffle.EpisodeShuffle
import com.nuvio.app.features.shuffle.ManageEpisodeShuffle
import com.nuvio.app.features.watching.application.WatchStatus
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ManageResumePromptTest {
    @Test
    fun consumesAnInterruptedSessionOnceBeforeLookingUpProgress() = runTest {
        val store = object : ResumePromptStore {
            var entered = false
            var video: String? = null
            override fun saveWasInPlayer(value: Boolean) { entered = value }
            override fun saveLastPlayerVideoId(videoId: String?) { video = videoId }
            override fun loadWasInPlayer() = entered
            override fun loadLastPlayerVideoId() = video
        }
        val lock = object : TransitionLock {
            override fun <T> locked(action: () -> T) = action()
        }
        val shuffle = EpisodeShuffle(lock, Random(1)) { error("No episode expected") }
        val reads = mutableListOf<String>()
        val prompts = ManageResumePrompt(
            store = store,
            progress = {
                assertFalse(store.entered)
                assertNull(store.video)
                reads.add(it)
                null
            },
            entries = { emptyList() },
            fetch = { _, _ -> error("No metadata expected") },
            shuffle = ManageEpisodeShuffle(shuffle, { 1 }, { null }, { _, _ -> }),
            watchedKeys = { emptySet() },
            watchStatus = WatchStatus { _, _ -> false },
            activeProfileId = { 1 },
            releaseContext = { error("No release expected") },
            resume = { error("No item expected") },
            nextUp = { _, _ -> error("No episode expected") },
        )
        prompts.markPlayerEntered("first")
        prompts.markPlayerExitedNormally()
        assertNull(prompts.consumeResumePrompt())
        prompts.markPlayerEntered("second")
        assertNull(prompts.consumeResumePrompt())
        assertNull(prompts.consumeResumePrompt())
        assertEquals(listOf("second"), reads)
    }
}

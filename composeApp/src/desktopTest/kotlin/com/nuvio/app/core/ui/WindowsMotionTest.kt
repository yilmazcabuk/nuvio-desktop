package com.nuvio.app.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.jelly.JellyFrame
import com.nuvio.app.core.ui.jelly.JellyMotion
import com.nuvio.app.isWindows
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsMotionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun appAndWindowsCanIndependentlyReduceMotion() {
        assertTrue(WindowsMotionSettings().enabled)
        assertFalse(WindowsMotionSettings(reduced = true).enabled)
        assertFalse(WindowsMotionSettings(systemReduced = true).enabled)
        assertFalse(WindowsMotionSettings(reduced = true, systemReduced = true).enabled)
    }

    @Test
    fun resultUpdatesAndHiddenTabsDoNotReplayGroupEntry() {
        var group by mutableStateOf(1)
        var count by mutableStateOf(3)
        var active by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalScreenActive provides active) {
                Box(Modifier.size(300.dp)) {
                    Text("Results $count", Modifier.windowsGroupReveal(group, animateInitial = false, offsetX = 24.dp))
                }
            }
        }
        fun left() = compose.onNodeWithText("Results $count").fetchSemanticsNode().boundsInRoot.left
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val rest = left()
        compose.runOnIdle { group++ }
        compose.mainClock.advanceTimeBy(48)
        if (isWindows) assertTrue(left() > rest) else assertEquals(rest, left())
        compose.mainClock.advanceTimeBy(240)
        assertEquals(rest, left())
        compose.runOnIdle { count++ }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(rest, left())
        compose.runOnIdle {
            active = false
            group++
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { active = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(rest, left())
    }

    @Test
    fun reducedMotionRemovesOnceWithoutWaitingForParticles() {
        var remove by mutableStateOf(false)
        var reduced by mutableStateOf(true)
        val events = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalWindowsMotion provides WindowsMotionSettings(reduced = reduced)) {
                DisintegratingContainer(
                    disintegrating = remove,
                    onDisintegrationStarted = { events += "remove" },
                    onDisintegrated = { events += "done" },
                ) { Box(Modifier.size(20.dp)) }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { remove = true }
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle {
            assertEquals(listOf("remove", "done"), events)
            reduced = false
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.runOnIdle { assertEquals(listOf("remove", "done"), events) }
    }

    @Test
    fun reducedTopBarPreservesGestureTargetsWithoutStartingSprings() {
        val motion = JellyMotion(initialIndex = 0, count = 4, animated = false)
        motion.resize(408f, 48f, 4)
        motion.select(2)
        assertEquals(JellyFrame(2f), motion.frame)
        motion.begin(54f, 16f)
        motion.drag(100f, 8f)
        assertEquals(1, motion.finish())
        assertEquals(JellyFrame(1f), motion.frame)
        assertFalse(motion.running)
    }
}

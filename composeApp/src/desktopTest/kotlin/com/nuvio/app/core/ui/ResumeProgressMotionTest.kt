package com.nuvio.app.core.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.nuvio.app.isWindows
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResumeProgressMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyChangesForTheSameVisibleVideoAnimate() {
        var progress by mutableFloatStateOf(0.2f)
        var videoId by mutableStateOf("episode-1")
        var active by mutableStateOf(true)
        var reduced by mutableStateOf(false)
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(
                    LocalScreenActive provides active,
                    LocalWindowsMotion provides WindowsMotionSettings(systemReduced = reduced),
                ) {
                    NuvioProgressBar(
                        progress = progress,
                        resumeVideoId = videoId,
                        modifier = Modifier.width(200.dp).testTag("resume"),
                        height = 12.dp,
                        trackColor = Color.Black,
                        fillColor = Color.White,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun filled(): Float {
            val frame = compose.onNodeWithTag("resume").captureToImage().toPixelMap()
            val pixels = (0 until frame.width).count { frame[it, frame.height / 2].red > 0.5f }
            return pixels.toFloat() / frame.width
        }

        assertEquals(0.2f, filled(), 0.01f)
        compose.runOnIdle { active = false }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { progress = 0.9f }
        compose.mainClock.advanceTimeBy(300)
        assertEquals(if (isWindows) 0.2f else 0.9f, filled(), 0.01f)
        compose.runOnIdle { active = true }
        compose.mainClock.advanceTimeBy(64)
        if (isWindows) assertTrue(filled() in 0.21f..0.88f)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(0.9f, filled(), 0.01f)

        compose.runOnIdle {
            videoId = "episode-2"
            progress = 0.3f
        }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0.3f, filled(), 0.01f)
        compose.runOnIdle {
            reduced = true
            progress = 0.7f
        }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0.7f, filled(), 0.01f)
    }
}

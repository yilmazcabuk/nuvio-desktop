package com.nuvio.app.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.InternalTestApi
import androidx.compose.ui.test.junit4.DesktopComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(InternalTestApi::class, InternalComposeUiApi::class, ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class MouseNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyBackNavigatesAndReleaseRearmsTheButton() {
        var count = 0
        compose.setContent { Box(Modifier.fillMaxSize().mouseNavigation { count++ }) }
        pressAndRelease(PointerButton.Forward)
        pressAndRelease(PointerButton.Back)
        pressAndRelease(PointerButton.Back)
        compose.runOnIdle { assertEquals(2, count) }
    }

    @Test
    fun playerConsumesBackBeforeAppNavigation() {
        var count = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().mouseNavigation { count++ }) {
                Box(Modifier.fillMaxSize().mouseNavigation())
            }
        }
        pressAndRelease(PointerButton.Back)
        compose.runOnIdle { assertEquals(0, count) }
    }

    private fun pressAndRelease(button: PointerButton) {
        compose.waitForIdle()
        compose.runOnUiThread {
            val scene = (compose as DesktopComposeTestRule).scene
            scene.sendPointerEvent(
                eventType = PointerEventType.Press,
                position = Offset(12f, 12f),
                buttons = PointerButtons(
                    isBackPressed = button == PointerButton.Back,
                    isForwardPressed = button == PointerButton.Forward,
                ),
                button = button,
            )
            scene.sendPointerEvent(
                eventType = PointerEventType.Release,
                position = Offset(12f, 12f),
                buttons = PointerButtons(),
                button = button,
            )
        }
    }
}

package com.nuvio.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class RootTabHostTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rapidSwitchesOnlyExposeAndClickTheSelectedTab() {
        var selected by mutableStateOf(AppScreenTab.Home)
        val clicks = mutableListOf<AppScreenTab>()
        compose.setContent {
            RootTabHost(selectedTab = selected) { tab ->
                Text(tab.name, Modifier.fillMaxSize().clickable { clicks += tab })
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val sequence = listOf(AppScreenTab.Search, AppScreenTab.Library, AppScreenTab.Search, AppScreenTab.Home)
        for (tab in sequence) {
            val previous = selected
            compose.runOnIdle { selected = tab }
            compose.mainClock.advanceTimeBy(48)
            compose.onNodeWithText(previous.name).assertDoesNotExist()
            compose.onNodeWithText(tab.name).performMouseInput { click() }
        }
        compose.runOnIdle { assertEquals(sequence, clicks) }
    }
}

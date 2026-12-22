package com.nuvio.app.features.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.LocalWindowsMotion
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.WindowsMotionSettings
import com.nuvio.app.isWindows
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalendarMonthMotionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun reversingMonthMidTransitionKeepsOnlyTheNewDatesClickable() {
        // February and March 2021 start on the same weekday. The 18th stays in the same column.
        val february = CalendarMonth(2021, 2)
        val march = february.plus(1)
        val state = CalendarUiState(firstMonth = february, lastMonth = march)
        var month by mutableStateOf(february)
        var reduced by mutableStateOf(false)
        val clicks = mutableListOf<Long>()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalWindowsMotion provides WindowsMotionSettings(reduced = reduced)) {
                    MonthDays(
                        state = state,
                        month = month,
                        selectedDay = month.firstDay,
                        firstDayOfWeek = 1,
                        collapse = null,
                        onDaySelected = { clicks += it },
                        modifier = Modifier.size(600.dp, 400.dp),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val date = compose.onNodeWithText("18")
        fun left() = date.fetchSemanticsNode().boundsInRoot.left
        val resting = left()

        compose.runOnIdle { month = march }
        compose.mainClock.advanceTimeBy(64)
        if (isWindows) assertTrue(left() > resting) else assertEquals(resting, left())
        date.performClick()
        compose.runOnIdle { month = february }
        compose.mainClock.advanceTimeBy(64)
        if (isWindows) assertTrue(left() < resting) else assertEquals(resting, left())
        date.performClick()

        compose.runOnIdle { reduced = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(resting, left())
        compose.runOnIdle { month = march }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(resting, left())
        date.performClick()
        compose.runOnIdle {
            assertEquals(listOf(march.firstDay + 17, february.firstDay + 17, march.firstDay + 17), clicks)
        }
    }
}

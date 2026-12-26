package com.nuvio.app.features.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioReorderableLazyColumn
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class HomePrefetchTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun budgetsRespectDisplayIntervalElapsedWorkAndRecentMisses() {
        assertEquals(4_000_000L, homePrefetchBudgetNanos(60, 0L, 0L))
        assertEquals(4_000_000L, homePrefetchBudgetNanos(0, 0L, 0L))
        assertEquals(2_083_333L, homePrefetchBudgetNanos(120, 0L, 0L))
        assertEquals(1_736_111L, homePrefetchBudgetNanos(144, 0L, 0L))
        assertEquals(250_000L, homePrefetchBudgetNanos(120, 6_000_000L, 0L))
        assertEquals(0L, homePrefetchBudgetNanos(120, 7_000_000L, 0L))
        assertEquals(1_041_666L, homePrefetchBudgetNanos(120, 0L, 16_666_666L))
    }

    @Test
    fun preparesTheNextRowWithoutMeasuringTheWholeList() {
        val state = LazyListState()
        val measured = mutableSetOf<Int>()
        compose.setContent {
            // The test clock advances frames, but Compose estimates work using wall time.
            // Give it enough time to fill the cache window even on a cold JVM.
            ProvideHomePrefetch(frameBudgetNanos = Long.MAX_VALUE) {
                NuvioReorderableLazyColumn(
                    state = state,
                    onReorder = null,
                    itemSpacing = 0.dp,
                    modifier = Modifier.size(600.dp, 500.dp),
                ) {
                    items(32) { index ->
                        Spacer(Modifier.size(600.dp, 350.dp).onSizeChanged { measured += index })
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(listOf(0, 1), state.layoutInfo.visibleItemsInfo.map { it.index })
            assertEquals(setOf(0, 1, 2), measured)
        }
    }
}

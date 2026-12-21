package com.nuvio.app.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

internal interface DesktopScrollbars {
    @Composable
    fun Horizontal(state: LazyListState, modifier: Modifier)

    @Composable
    fun Vertical(state: LazyListState, modifier: Modifier, backgroundColor: Color?)

    @Composable
    fun Vertical(state: LazyGridState, modifier: Modifier, backgroundColor: Color?)

    @Composable
    fun Vertical(state: ScrollState, modifier: Modifier, backgroundColor: Color?)
}

internal expect val desktopScrollbars: DesktopScrollbars?

@Composable
internal fun DesktopHorizontalScrollbar(state: LazyListState, modifier: Modifier) {
    desktopScrollbars?.Horizontal(state, modifier)
}

@Composable
internal fun NuvioDesktopVerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
) {
    desktopScrollbars?.Vertical(state, modifier, backgroundColor)
}

@Composable
internal fun NuvioDesktopVerticalScrollbar(
    state: LazyGridState,
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
) {
    desktopScrollbars?.Vertical(state, modifier, backgroundColor)
}

@Composable
internal fun NuvioDesktopVerticalScrollbar(
    state: ScrollState,
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
) {
    desktopScrollbars?.Vertical(state, modifier, backgroundColor)
}

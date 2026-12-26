package com.nuvio.app.features.home

import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.awt.LocalAwtWindow
import androidx.compose.ui.platform.LocalPlatformPrefetchScheduler
import androidx.compose.ui.platform.PlatformPrefetchRequest
import androidx.compose.ui.platform.PlatformPrefetchRequestScope
import androidx.compose.ui.platform.PlatformPrefetchScheduler
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.LocalListCacheWindow
import java.awt.GraphicsDevice
import java.awt.Window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private const val MaxPrefetchBudgetNanos = 4_000_000L
private const val MaxDeferredFrames = 24
private val HomeCacheWindow = LazyLayoutCacheWindow(ahead = 360.dp, behind = 100.dp, isNonScrollCachingEnabled = true)

@Composable
internal actual fun ProvideHomePrefetch(content: @Composable () -> Unit) {
    ProvideHomePrefetch(null, content)
}

@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun ProvideHomePrefetch(frameBudgetNanos: Long?, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val window = if (frameBudgetNanos == null) LocalAwtWindow.current else null
    val scheduler = remember(scope, frameBudgetNanos, window) { RowPrefetchScheduler(scope, frameBudgetNanos, window) }
    CompositionLocalProvider(
        LocalPlatformPrefetchScheduler provides scheduler,
        LocalListCacheWindow provides HomeCacheWindow,
        content = content,
    )
}

/** Reserve the last quarter for rendering and back off after a missed frame. */
internal fun homePrefetchBudgetNanos(refreshHz: Int, elapsedNanos: Long, previousIntervalNanos: Long): Long {
    val interval = 1_000_000_000L / (refreshHz.takeIf { it in 24..1000 } ?: 60)
    val remaining = (interval - interval / 4 - elapsedNanos).coerceAtLeast(0L)
    val cap = minOf(MaxPrefetchBudgetNanos, interval / 4)
    return minOf(remaining, if (previousIntervalNanos > interval + interval / 2) cap / 2 else cap)
}

@OptIn(InternalComposeUiApi::class)
private class RowPrefetchScheduler(
    private val scope: CoroutineScope,
    private val fixedBudgetNanos: Long?,
    private val window: Window?,
) : PlatformPrefetchScheduler, PlatformPrefetchRequestScope {
    private val pending = ArrayDeque<PlatformPrefetchRequest>()
    private var running = false
    private var frameStartNanos = 0L
    private var frameBudgetNanos = 0L
    private var display: GraphicsDevice? = null
    private var refreshHz = 0

    private fun currentRefreshHz(): Int {
        // Moving the window between monitors can change the frame interval without a DPI change.
        val device = window?.graphicsConfiguration?.device
        if (device !== display) {
            display = device
            refreshHz = runCatching { device?.displayMode?.refreshRate }.getOrNull() ?: 0
        }
        return refreshHz
    }

    override fun availableTimeNanos() = (frameBudgetNanos - (System.nanoTime() - frameStartNanos)).coerceAtLeast(0L)

    override fun scheduleHighPriorityPrefetch(request: PlatformPrefetchRequest) {
        pending.addFirst(request)
        schedule()
    }

    override fun scheduleLowPriorityPrefetch(request: PlatformPrefetchRequest) {
        pending.addLast(request)
        schedule()
    }

    private fun schedule() {
        if (running) return
        running = true
        scope.launch {
            var deferred: PlatformPrefetchRequest? = null
            var deferrals = 0
            var previousFrame = 0L
            var missedBudgets = 0
            while (pending.isNotEmpty()) {
                val frame = withFrameNanos { System.nanoTime() }
                yield()
                val hz = currentRefreshHz()
                frameStartNanos = System.nanoTime()
                frameBudgetNanos = fixedBudgetNanos ?: homePrefetchBudgetNanos(
                    refreshHz = hz,
                    elapsedNanos = frameStartNanos - frame,
                    previousIntervalNanos = if (previousFrame == 0L) 0L else frame - previousFrame,
                )
                previousFrame = frame
                if (frameBudgetNanos == 0L) {
                    if (++missedBudgets >= MaxDeferredFrames) pending.clear()
                    continue
                }
                missedBudgets = 0
                while (pending.isNotEmpty() && availableTimeNanos() > 0) {
                    val request = pending.removeFirst()
                    if (with(request) { this@RowPrefetchScheduler.execute() }) {
                        deferrals = if (request === deferred) deferrals + 1 else 1
                        deferred = request
                        if (deferrals < MaxDeferredFrames) pending.addFirst(request)
                        break
                    }
                }
            }
            running = false
        }
    }
}

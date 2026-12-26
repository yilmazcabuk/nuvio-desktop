package com.nuvio.app.features.player.desktop

import com.nuvio.app.core.storage.BufferedStoreWrite
import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Persists desktop window mode/geometry across launches:
 * - whether the app was last closed in fullscreen mode
 * - the last windowed (non-fullscreen) position and size
 *
 * This is intentionally a global (non profile-scoped) preference: it reflects
 * the state of the OS window itself rather than per-user app data.
 */
internal data class DesktopWindowGeometry(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    // A window caught mid-transition (fullscreen toggle, monitor change) can report
    // a sliver such as 1x38. Restoring that leaves an invisible window (#1116).
    val hasUsableSize: Boolean
        get() = width >= MinUsableSize && height >= MinUsableSize

    companion object {
        const val MinUsableSize = 200f
    }
}

internal object DesktopWindowModeStorage {
    private const val WasFullscreenKey = "was_fullscreen"
    private const val WasMaximizedKey = "was_maximized"
    private const val WindowXKey = "window_x"
    private const val WindowYKey = "window_y"
    private const val WindowWidthKey = "window_width"
    private const val WindowHeightKey = "window_height"
    private val store = DesktopStorage.store("nuvio_window_state")
    private val geometryWrites = BufferedStoreWrite<DesktopWindowGeometry>(
        scope = CoroutineScope(Dispatchers.IO),
        intervalMs = 300L,
    ) { geometry ->
        store.putStrings(
            mapOf(
                WindowXKey to geometry.x.toString(),
                WindowYKey to geometry.y.toString(),
                WindowWidthKey to geometry.width.toString(),
                WindowHeightKey to geometry.height.toString(),
            ),
        )
    }

    fun loadWasFullscreen(): Boolean =
        store.getBoolean(WasFullscreenKey) ?: false

    fun saveWasFullscreen(fullscreen: Boolean) {
        store.putBoolean(WasFullscreenKey, fullscreen)
    }

    fun loadWasMaximized(): Boolean? =
        store.getBoolean(WasMaximizedKey)

    fun saveWasMaximized(maximized: Boolean) {
        store.putBoolean(WasMaximizedKey, maximized)
    }

    fun loadWindowedGeometry(): DesktopWindowGeometry? {
        val x = store.getFloat(WindowXKey) ?: return null
        val y = store.getFloat(WindowYKey) ?: return null
        val width = store.getFloat(WindowWidthKey) ?: return null
        val height = store.getFloat(WindowHeightKey) ?: return null
        val geometry = DesktopWindowGeometry(x = x, y = y, width = width, height = height)
        if (!geometry.hasUsableSize) return null
        val onScreen = runCatching {
            java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { device ->
                val bounds = device.defaultConfiguration.bounds
                val centerX = x + width / 2
                val centerY = y + height / 2
                centerX >= bounds.x && centerX < bounds.x + bounds.width &&
                    centerY >= bounds.y && centerY < bounds.y + bounds.height
            }
        }.getOrDefault(true)
        if (!onScreen) return null
        return geometry
    }

    fun saveWindowedGeometry(geometry: DesktopWindowGeometry) {
        if (!geometry.hasUsableSize) return
        geometryWrites.schedule(geometry)
    }

    fun flush() = geometryWrites.flush()
}

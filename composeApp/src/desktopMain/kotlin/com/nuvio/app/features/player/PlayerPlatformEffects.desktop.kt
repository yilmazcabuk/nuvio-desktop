package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.IntSize
import com.nuvio.app.features.player.desktop.DesktopPlayerPictureInPicture
import com.nuvio.app.features.player.desktop.NativePlayerBridge

@Composable
actual fun EnterImmersivePlayerMode(keepScreenAwake: Boolean) {
    val keepAwakeController = remember { DesktopKeepAwakeController() }

    SideEffect {
        keepAwakeController.setEnabled(keepScreenAwake)
    }

    DisposableEffect(keepAwakeController) {
        onDispose {
            keepAwakeController.close()
        }
    }
}

@Composable
actual fun ManagePlayerPictureInPicture(
    isPlaying: Boolean,
    videoSize: IntSize,
) {
    SideEffect {
        DesktopPlayerPictureInPicture.update(isPlaying = isPlaying, videoSize = videoSize)
    }

    DisposableEffect(Unit) {
        onDispose {
            DesktopPlayerPictureInPicture.clear()
        }
    }
}

@Composable
actual fun rememberIsInPictureInPicture(): Boolean {
    val version by DesktopPlayerPictureInPicture.changes.collectAsState()
    return version >= 0 && DesktopPlayerPictureInPicture.isEnabled
}

@Composable
internal actual fun rememberAudioOutputKey(enabled: Boolean): String? = null

actual fun togglePlayerPictureInPicture() {
    DesktopPlayerPictureInPicture.toggle()
}

private class DesktopKeepAwakeController : AutoCloseable {
    private var windowsDisplaySleepInhibited = false

    fun setEnabled(inhibited: Boolean) {
        if (windowsDisplaySleepInhibited == inhibited) return

        val applied = runCatching {
            NativePlayerBridge.setWindowsDisplaySleepInhibited(inhibited)
        }.getOrDefault(false)
        if (applied) {
            windowsDisplaySleepInhibited = inhibited
        }
    }

    override fun close() {
        setEnabled(false)
    }
}

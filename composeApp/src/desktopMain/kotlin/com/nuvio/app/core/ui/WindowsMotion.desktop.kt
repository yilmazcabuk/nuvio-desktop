package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalWindowInfo
import com.nuvio.app.features.settings.WindowsMotionPreferences
import com.nuvio.app.isWindows

@Composable
internal fun ProvideWindowsMotion(content: @Composable () -> Unit) {
    if (!isWindows) {
        content()
        return
    }
    var reduced by remember { mutableStateOf(WindowsMotionPreferences.reduced) }
    // Re-read Windows accessibility settings after returning from the Settings app.
    val systemReduced = remember(LocalWindowInfo.current.isWindowFocused) { WindowsMotionPreferences.systemReduced() }
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val systemDisabled = systemReduced || scale?.scaleFactor == 0f
    val settings = remember(reduced, systemDisabled) {
        WindowsMotionSettings(reduced, systemDisabled) { value ->
            reduced = value
            WindowsMotionPreferences.reduced = value
        }
    }
    CompositionLocalProvider(LocalWindowsMotion provides settings, content = content)
}

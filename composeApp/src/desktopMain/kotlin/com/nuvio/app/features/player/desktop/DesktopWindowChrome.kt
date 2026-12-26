package com.nuvio.app.features.player.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Window

private const val NuvioWindowBackgroundRgb = 0x0D0D0D
private const val NuvioWindowTextRgb = 0xF5F7F8

internal suspend fun applyNativeDesktopWindowChrome(window: Window) {
    // A cold install can still be extracting DLLs when the first window appears.
    val loaded = withContext(Dispatchers.IO) {
        runCatching { NativePlayerBridge.ensureLoaded() }.isSuccess
    }
    if (!loaded || !window.isDisplayable) return
    runCatching {
        NativePlayerBridge.applyWindowChrome(
            windowHwnd = AwtNativeViewResolver.resolveNativeViewPointer(window),
            darkMode = true,
            captionColorRgb = NuvioWindowBackgroundRgb,
            borderColorRgb = NuvioWindowBackgroundRgb,
            textColorRgb = NuvioWindowTextRgb,
        )
    }
}

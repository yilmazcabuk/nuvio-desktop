package com.nuvio.app.features.settings

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.isWindows
import com.sun.jna.Native
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

private const val SPI_GETCLIENTAREAANIMATION = 0x1042
private const val ReducedMotionKey = "reduce_motion"

private interface WindowsAnimationApi : StdCallLibrary {
    fun SystemParametersInfoW(action: Int, parameter: Int, result: IntByReference, flags: Int): Int
}

internal object WindowsMotionPreferences {
    private val store by lazy { DesktopStorage.store("nuvio_desktop_motion") }
    private val animationApi by lazy { Native.load("user32", WindowsAnimationApi::class.java) }

    var reduced: Boolean
        get() = store.getBoolean(ReducedMotionKey) ?: false
        set(value) = store.putBoolean(ReducedMotionKey, value)

    fun systemReduced(): Boolean = isWindows && runCatching {
        val enabled = IntByReference()
        animationApi.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, enabled, 0) != 0 && enabled.value == 0
    }.getOrDefault(false)
}

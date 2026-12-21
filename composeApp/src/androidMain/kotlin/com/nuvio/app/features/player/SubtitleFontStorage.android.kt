package com.nuvio.app.features.player

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun replaceSubtitleFontFile(temporary: File, target: File) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    } else {
        // On Android 24–25 renameTo uses a same-directory POSIX rename.
        check(temporary.renameTo(target))
    }
}

internal actual object SubtitleFontStorage {
    private val files = JvmSubtitleFontFiles {
        requireNotNull(PlayerSettingsStorage.applicationContext()).filesDir
    }

    actual fun defaultFamily(): FontFamily = FontFamily.SansSerif

    actual fun read(name: String): ByteArray? = files.read(name)

    actual fun write(name: String, bytes: ByteArray) = files.write(name, bytes)

    actual fun remove(name: String) { files.file(name).delete() }

    actual fun fontFamily(id: String): FontFamily? = files.file(id).takeIf { it.isFile }?.let {
        FontFamily(Typeface.createFromFile(it))
    }

    actual fun lineHeightEm(id: String): Float? = when (id) {
        "serif" -> paintLineHeightEm(Typeface.SERIF)
        "mono" -> paintLineHeightEm(Typeface.MONOSPACE)
        "default", "sans" -> paintLineHeightEm(Typeface.DEFAULT)
        else -> read(id)?.let(::subtitleFontLineHeightEm) ?: paintLineHeightEm(Typeface.DEFAULT)
    }

    private fun paintLineHeightEm(typeface: Typeface): Float {
        val metrics = Paint().apply {
            this.typeface = typeface
            textSize = 100f
        }.fontMetrics
        return (metrics.bottom - metrics.top) / 100f
    }
}

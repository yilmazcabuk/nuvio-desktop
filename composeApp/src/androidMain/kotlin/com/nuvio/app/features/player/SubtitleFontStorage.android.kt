package com.nuvio.app.features.player

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.File

internal actual object SubtitleFontStorage {
    actual fun defaultFamily(): FontFamily = FontFamily.SansSerif

    private fun file(name: String): File {
        require(name == "fonts.json" || name.matches(Regex("custom-[a-f0-9-]{36}")))
        val context = requireNotNull(PlayerSettingsStorage.applicationContext())
        return File(context.filesDir, "subtitle-fonts").resolve(name)
    }

    actual fun read(name: String): ByteArray? = file(name).takeIf {
        it.isFile && it.length() <= MaxSubtitleFontBytes
    }?.readBytes()

    actual fun write(name: String, bytes: ByteArray) {
        val target = file(name)
        target.parentFile?.mkdirs()
        val temporary = File(target.path + ".tmp")
        temporary.writeBytes(bytes)
        check(temporary.renameTo(target))
    }

    actual fun remove(name: String) { file(name).delete() }

    actual fun fontFamily(id: String): FontFamily? = file(id).takeIf { it.isFile }?.let {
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

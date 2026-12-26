package com.nuvio.app.features.player

import java.io.File

internal class JvmSubtitleFontFiles(private val root: () -> File) {
    fun file(name: String): File {
        SubtitleFontFileNames.validate(name)
        return root().resolve(SubtitleFontFileNames.DIRECTORY).resolve(name)
    }

    fun read(name: String): ByteArray? = file(name).takeIf {
        it.isFile && it.length() <= MaxSubtitleFontBytes
    }?.readBytes()

    fun write(name: String, bytes: ByteArray) {
        val target = file(name)
        val directory = requireNotNull(target.parentFile)
        directory.mkdirs()
        val temporary = File.createTempFile("font-", ".tmp", directory)
        try {
            temporary.writeBytes(bytes)
            replaceSubtitleFontFile(temporary, target)
        } finally {
            temporary.delete()
        }
    }
}

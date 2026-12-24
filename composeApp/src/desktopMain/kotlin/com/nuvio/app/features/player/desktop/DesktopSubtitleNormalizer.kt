package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.autosync.AutoSyncSubtitleHttp
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

internal object DesktopSubtitleNormalizer {
    private const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024

    // Leading music-note TM marker at start of line or after dialogue dash/HTML/ASS tag,
    // followed by whitespace, end of line, or closing tag (avoids brand names like "Sony™").
    private val leadingTmMusicRegex = Regex(
        """(^|(?:\{\\[^}]*\})+|(?:<[^/>][^>]*>)+|^\s*-\s*)™(?=\s|$|<|\{)""",
        RegexOption.MULTILINE,
    )

    // Trailing music-note TM marker preceded by whitespace or opening tag (avoids "Dolby™").
    private val trailingTmMusicRegex = Regex(
        """(?<=\s|>)™(?=\s*(?:</[^>]+>|\{\\[^}]*\})*\s*$)""",
        RegexOption.MULTILINE,
    )

    private val cacheDir: File by lazy {
        Files.createTempDirectory("nuvio-subtitles-").toFile().apply { deleteOnExit() }
    }

    /**
     * Repairs common UTF-8/Windows-1252 music-note mojibake and caption OCR `™` markers
     * while leaving genuine brand trademarks (e.g. `Dolby™`, `Sony™`) intact.
     */
    fun normalizeSubtitleText(raw: String): String {
        val text = raw
            .removePrefix("\uFEFF")
            .replace("â™ª", "♪")
            .replace("â™«", "♫")
            .replace("â™©", "♩")
            .replace("â™¬", "♬")
        if ('™' !in text) return text
        val withLeading = leadingTmMusicRegex.replace(text) { match ->
            "${match.groupValues[1]}♪"
        }
        return trailingTmMusicRegex.replace(withLeading, "♪")
    }

    /**
     * Downloads an HTTP(S) subtitle through [AutoSyncSubtitleHttp] (which runs
     * `SubtitleCharsetDetector`), normalizes music symbols, and writes a clean UTF-8 file
     * for libmpv. Returns [url] unchanged for local paths or if download/IO fails.
     */
    suspend fun prepareForMpv(url: String): String {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return url
        }
        return runCatching {
            val response = AutoSyncSubtitleHttp.get(
                url = trimmed,
                headers = emptyMap(),
                maxResponseBodyBytes = MAX_SUBTITLE_BYTES,
            )
            if (response.status !in 200..299 || response.body.isBlank()) return url
            val normalized = normalizeSubtitleText(response.body)
            val extension = detectExtension(trimmed, normalized)
            val file = File(cacheDir, "${sha256Prefix(trimmed)}.$extension")
            file.writeText(normalized, Charsets.UTF_8)
            file.deleteOnExit()
            file.absolutePath
        }.getOrElse { url }
    }

    internal fun detectExtension(url: String, content: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".ass") || content.contains("[Script Info]", ignoreCase = true) -> "ass"
            path.endsWith(".ssa") -> "ssa"
            path.endsWith(".vtt") || content.trimStart().startsWith("WEBVTT") -> "vtt"
            else -> "srt"
        }
    }

    private fun sha256Prefix(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}

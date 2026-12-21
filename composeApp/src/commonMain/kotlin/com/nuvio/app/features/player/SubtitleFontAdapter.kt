package com.nuvio.app.features.player

import androidx.compose.ui.text.font.FontFamily
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Serializable
private data class StoredSubtitleFont(val id: String, val name: String)

@OptIn(ExperimentalUuidApi::class)
internal val SubtitleFonts = ManageSubtitleFonts(PlatformSubtitleFonts) { "custom-${Uuid.random()}" }

private object PlatformSubtitleFonts : SubtitleFontStore {
    override fun installed(): List<SubtitleFont> = runCatching {
        val bytes = SubtitleFontStorage.read(SubtitleFontFileNames.INDEX) ?: return emptyList()
        Json.decodeFromString<List<StoredSubtitleFont>>(bytes.decodeToString())
            .filter { SubtitleFontFileNames.isCustomId(it.id) }
            .map { SubtitleFont(it.id, it.name) }
    }.getOrDefault(emptyList())

    override fun saveIndex(fonts: List<SubtitleFont>) {
        val entries = fonts.map { StoredSubtitleFont(it.id, it.name) }
        SubtitleFontStorage.write(SubtitleFontFileNames.INDEX, Json.encodeToString(entries).encodeToByteArray())
    }

    override fun read(id: String) = SubtitleFontStorage.read(id)
    override fun write(id: String, bytes: ByteArray) = SubtitleFontStorage.write(id, bytes)
    override fun canRender(id: String) = SubtitleFontStorage.fontFamily(id) != null
    override fun remove(id: String) = SubtitleFontStorage.remove(id)
}

internal fun resolveSubtitleLineHeight(id: String): Float? =
    runCatching { SubtitleFontStorage.lineHeightEm(id) }.getOrNull()

internal fun resolveSubtitleFamily(id: String): FontFamily = when (id) {
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    "default" -> SubtitleFontStorage.defaultFamily()
    "sans" -> FontFamily.SansSerif
    else -> runCatching { SubtitleFontStorage.fontFamily(id) }.getOrNull() ?: SubtitleFontStorage.defaultFamily()
}

internal expect object SubtitleFontStorage {
    fun defaultFamily(): FontFamily
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    fun remove(name: String)
    fun fontFamily(id: String): FontFamily?
    fun lineHeightEm(id: String): Float?
}

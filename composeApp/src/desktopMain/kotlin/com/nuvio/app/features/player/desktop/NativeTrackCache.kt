package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.player.AudioTrack
import com.nuvio.app.features.player.mpvSubtitleTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

/** Revisions are scoped to one player. Only decode and map a list when libmpv reports changes. */
internal class NativeTrackCache(private val readChanges: (Long, Long) -> String?) {
    private var player = 0L
    private var cached = NativeTrackLists()

    @Synchronized
    fun read(handle: Long): NativeTrackLists {
        if (handle != player) {
            player = handle
            cached = NativeTrackLists()
        }
        if (handle != 0L) {
            runCatching {
                readChanges(handle, cached.revision)?.let { cached = json.decodeFromString<NativeTrackLists>(it) }
            }
        }
        return cached
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
internal class NativeTrackLists(
    val revision: Long = 0L,
    val audioTracks: List<NativeMpvTrack> = emptyList(),
    val subtitleTracks: List<NativeMpvTrack> = emptyList(),
) {
    @Transient
    val audio = audioTracks.map { track ->
        AudioTrack(
            index = track.index,
            id = track.id,
            label = track.label,
            language = track.language.takeUnless(String::isBlank),
            isSelected = track.selected,
        )
    }

    // Keep the original mpv indices so an external track never shifts a built-in selection.
    @Transient
    val builtInSubtitles = subtitleTracks.filterNot { it.external }.map { track ->
        mpvSubtitleTrack(
            index = track.index,
            id = track.id,
            label = track.label,
            language = track.language,
            selected = track.selected,
            forced = track.forced,
            codec = track.codec,
            hideRedundantLanguage = true,
        )
    }
}

@Serializable
internal data class NativeMpvTrack(
    val index: Int = 0,
    val id: String = "",
    val label: String = "",
    val language: String = "",
    val codec: String = "",
    val selected: Boolean = false,
    val forced: Boolean = false,
    val external: Boolean = false,
)

package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.player.PlayerControlsAction
import com.nuvio.app.features.player.PlayerControlsState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativePlayerControlsJsonTest {
    @Test
    fun toPlayerControlsActionMapsKnownAndLegacyActions() {
        assertEquals(PlayerControlsAction.ToggleChrome, "toggleChrome".toPlayerControlsAction())
        assertEquals(PlayerControlsAction.TogglePlayback, "toggle".toPlayerControlsAction())
        assertEquals(PlayerControlsAction.KeyboardTogglePlayback, "keyboardToggle".toPlayerControlsAction())
        assertEquals(PlayerControlsAction.PictureInPicture, "pictureInPicture".toPlayerControlsAction())
        assertEquals(PlayerControlsAction.PictureInPicture, "pip".toPlayerControlsAction())
        assertEquals(PlayerControlsAction.VideoSettings, "videoSettings".toPlayerControlsAction())
        assertNull("unknownAction".toPlayerControlsAction())
    }

    @Test
    fun nativeControlsStructureKeyIgnoresVolatilePlaybackTicks() {
        val base = PlayerControlsState(title = "Dune")
        val updated = base.copy(
            isPlaying = true,
            isLoading = true,
            durationMs = 7_200_000L,
            positionMs = 123_456L,
            bufferedPositionMs = 200_000L,
        )

        assertEquals(base.nativeControlsStructureKey(), updated.nativeControlsStructureKey())
    }

    @Test
    fun toControlsJsonProducesValidJsonAndEscapesStrings() {
        val state = PlayerControlsState(
            title = "Line 1\n\"Quoted\"",
            episodeText = "S01E02",
            isPlaying = true,
            durationMs = 60_000L,
            positionMs = 15_000L,
        )

        val encoded = state.toControlsJson(
            isFullscreen = true,
            reduceMotion = false,
            onImageReady = {},
        )
        val json = Json.parseToJsonElement(encoded).jsonObject

        assertEquals("Line 1\n\"Quoted\"", json["title"]?.jsonPrimitive?.content)
        assertEquals("S01E02", json["episodeText"]?.jsonPrimitive?.content)
        assertEquals(true, json["isPlaying"]?.jsonPrimitive?.boolean)
        assertEquals(true, json["isFullscreen"]?.jsonPrimitive?.boolean)
        assertEquals(false, json["reduceMotion"]?.jsonPrimitive?.boolean)
        assertTrue(encoded.startsWith("{") && encoded.endsWith("}"))
    }
}

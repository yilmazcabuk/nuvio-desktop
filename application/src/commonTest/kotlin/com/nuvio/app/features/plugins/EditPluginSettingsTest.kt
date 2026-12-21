package com.nuvio.app.features.plugins

import kotlin.test.Test
import kotlin.test.assertEquals

class EditPluginSettingsTest {
    @Test
    fun invalidSelectionsAndDisplayOnlyFieldsCannotOverwriteSavedValues() {
        val fields = listOf(
            PluginSettingField(PluginFieldKind.Header, "title", "", null, "", emptyList(), ""),
            PluginSettingField(PluginFieldKind.Select, "region", "", null, "", listOf(PluginSettingOption("a", "A")), ""),
            PluginSettingField(PluginFieldKind.Toggle, "on", "", null, "", emptyList(), "true"),
        )
        val editor = EditPluginSettings(fields) { text, toggles ->
            assertEquals(emptyMap(), text)
            assertEquals(emptyMap(), toggles)
        }
        editor.save(mapOf("title" to "new", "region" to "unknown", "on" to "not a boolean"))
    }
}

package com.nuvio.app.features.plugins

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class PluginSettingsCodecTest {
    @Test
    fun editsRetainUnknownKeysAndTheOriginalWireTypes() {
        val layout = """
            [
              {"type":"text","key":"name","label":"Name"},
              {"type":"toggle","key":"enabled","defaultValue":true},
              {"type":"select","key":"quality","options":[{"label":"High","value":"hd"}]},
              {"type":"future","key":"extra"}
            ]
        """.trimIndent()
        var saved = ""
        val editor = pluginSettingsEditor(layout, """{"extra":{"list":[1,true]},"name":"Old","n":4}""") { saved = it }
        assertEquals(listOf("Old", "true", ""), editor.fields.map { it.value })
        editor.save(mapOf("name" to "Name", "enabled" to "false", "quality" to "hd", "extra" to "ignored"))
        assertEquals(
            Json.parseToJsonElement("""{"extra":{"list":[1,true]},"name":"Name","n":4,"enabled":false,"quality":"hd"}"""),
            Json.parseToJsonElement(saved),
        )
    }

    @Test
    fun malformedLayoutAndSavedDataFallBackToAnEmptyForm() {
        val editor = pluginSettingsEditor("not JSON", "[]") { assertEquals("{}", it) }
        assertEquals(emptyList(), editor.fields)
        editor.save(emptyMap())
    }
}

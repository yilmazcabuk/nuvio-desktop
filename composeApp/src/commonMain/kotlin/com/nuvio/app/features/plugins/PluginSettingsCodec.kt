package com.nuvio.app.features.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal fun pluginSettingsEditor(
    layoutJson: String,
    savedJson: String?,
    save: (String) -> Unit,
): EditPluginSettings {
    val layout = runCatching { Json.parseToJsonElement(layoutJson) as? JsonArray }.getOrNull()
    val settings = savedJson?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    val fields = layout.orEmpty().mapNotNull { element ->
        val field = element as? JsonObject ?: return@mapNotNull null
        val kind = when (field.text("type")) {
            "header" -> PluginFieldKind.Header
            null, "info" -> PluginFieldKind.Info
            "text" -> PluginFieldKind.Text
            "select" -> PluginFieldKind.Select
            "toggle" -> PluginFieldKind.Toggle
            else -> return@mapNotNull null
        }
        val key = field.text("key").orEmpty()
        val options = (field["options"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map {
            PluginSettingOption(it.text("value").orEmpty(), it.text("label").orEmpty())
        }
        PluginSettingField(
            kind = kind,
            key = key,
            label = field.text("label").orEmpty(),
            description = field.text("description"),
            placeholder = field.text("placeholder").orEmpty(),
            options = options,
            value = settings?.text(key) ?: when (kind) {
                PluginFieldKind.Select -> field.text("defaultValue").orEmpty()
                PluginFieldKind.Toggle -> field.text("defaultValue") ?: "false"
                else -> ""
            },
        )
    }
    return EditPluginSettings(fields) { text, toggles ->
        val payload = buildJsonObject {
            settings?.forEach { (key, value) -> put(key, value) }
            text.forEach { (key, value) -> put(key, value) }
            toggles.forEach { (key, value) -> put(key, value) }
        }
        save(payload.toString())
    }
}

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

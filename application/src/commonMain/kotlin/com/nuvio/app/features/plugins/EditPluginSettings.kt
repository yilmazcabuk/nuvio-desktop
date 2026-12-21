package com.nuvio.app.features.plugins

data class PluginSettingOption(val value: String, val label: String)

enum class PluginFieldKind { Header, Info, Text, Select, Toggle }

data class PluginSettingField(
    val kind: PluginFieldKind,
    val key: String,
    val label: String,
    val description: String?,
    val placeholder: String,
    val options: List<PluginSettingOption>,
    val value: String,
)

/** Only changed controls are written. Unrecognized keys and untouched values stay with the adapter. */
class EditPluginSettings(
    val fields: List<PluginSettingField>,
    private val write: (text: Map<String, String>, toggles: Map<String, Boolean>) -> Unit,
) {
    fun save(changes: Map<String, String>) {
        val text = mutableMapOf<String, String>()
        val toggles = mutableMapOf<String, Boolean>()
        fields.forEach { field ->
            val value = changes[field.key] ?: return@forEach
            when (field.kind) {
                PluginFieldKind.Toggle -> value.toBooleanStrictOrNull()?.let { toggles[field.key] = it }
                PluginFieldKind.Text -> text[field.key] = value
                PluginFieldKind.Select -> if (field.options.any { it.value == value }) text[field.key] = value
                else -> Unit
            }
        }
        write(text, toggles)
    }
}

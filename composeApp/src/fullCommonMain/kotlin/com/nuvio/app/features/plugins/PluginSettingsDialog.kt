package com.nuvio.app.features.plugins

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.Menu
import com.nuvio.app.core.ui.MenuItem
import com.nuvio.app.core.ui.NuvioInputField

@Composable
fun PluginSettingsDialog(
    scraperId: String,
    scraperName: String,
    layoutJson: String,
    onDismiss: () -> Unit
) {
    val editor = remember(scraperId, layoutJson) { openPluginSettings(scraperId, layoutJson) }
    val changes = remember(editor) { mutableStateMapOf<String, String>() }

    DialogSurface(
        onDismissRequest = onDismiss,
        title = "$scraperName Settings",
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            editor.fields.forEach { field ->
                val key = field.key
                val label = field.label
                val description = field.description
                val currentValue = changes[key] ?: field.value
                when (field.kind) {
                    PluginFieldKind.Header -> {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    PluginFieldKind.Info -> {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PluginFieldKind.Text -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = label, style = MaterialTheme.typography.labelLarge)
                            NuvioInputField(
                                value = currentValue,
                                onValueChange = { changes[key] = it },
                                placeholder = field.placeholder
                            )
                            description?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    PluginFieldKind.Select -> {
                        val options = field.options

                        var expanded by remember { mutableStateOf(false) }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = label, style = MaterialTheme.typography.labelLarge)
                            Box {
                                OutlinedButton(
                                    onClick = { expanded = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val selectedLabel = options.find { it.value == currentValue }?.label ?: currentValue

                                        Text(text = selectedLabel.ifBlank { "Select option" })
                                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                                    }
                                }
                                Menu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                    modifier = Modifier.fillMaxWidth(0.8f)
                                ) {
                                    options.forEach { option ->
                                        val optionLabel = option.label
                                        val optionValue = option.value
                                        MenuItem(
                                            text = optionLabel,
                                            selected = optionValue == currentValue,
                                            onClick = {
                                                changes[key] = optionValue
                                                expanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            description?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    PluginFieldKind.Toggle -> {
                        val value = currentValue.toBoolean()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = label, style = MaterialTheme.typography.bodyLarge)
                                description?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = value,
                                onCheckedChange = { changes[key] = it.toString() }
                            )
                        }
                    }
                }
            }

        }

        DialogButtons {
            DialogButton(
                text = "Cancel",
                onClick = onDismiss,
            )
            DialogButton(
                text = "Save",
                onClick = {
                    editor.save(changes)
                    onDismiss()
                },
                style = DialogButtonStyle.Primary,
            )
        }
    }
}

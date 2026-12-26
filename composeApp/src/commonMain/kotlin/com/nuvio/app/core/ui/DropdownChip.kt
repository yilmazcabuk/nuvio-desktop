package com.nuvio.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.ControllerManager
import com.nuvio.app.controller.RegisterControllerHandler
import com.nuvio.app.controller.controllerFocusable
import kotlinx.coroutines.delay

data class NuvioDropdownOption(
    val key: String,
    val label: String,
)

@Composable
fun NuvioDropdownChip(
    title: String,
    label: String,
    selectedKey: String?,
    options: List<NuvioDropdownOption>,
    enabled: Boolean = true,
    onSelected: (NuvioDropdownOption) -> Unit,
    modifier: Modifier = Modifier,
    focusId: String? = null,
    fillWidth: Boolean = false,
) {
    val tokens = MaterialTheme.nuvio
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .clip(tokens.shapes.compactCard)
                .background(tokens.colors.surface)
                .then(
                    if (enabled) {
                        Modifier
                            .clickable { expanded = true }
                            .controllerFocusable(
                                id = focusId ?: "dropdown_chip_$title",
                                zone = ControllerFocusZone.Content,
                                groupKey = "discover_filters",
                                enabled = enabled,
                                selectLabel = label,
                                onSelect = { expanded = true },
                            )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = NuvioTokens.Space.s12, vertical = tokens.components.chipVerticalPadding),
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = (if (fillWidth) Modifier.weight(1f) else Modifier)
                    .windowsGroupReveal(selectedKey, animateInitial = false),
            )
            Icon(
                imageVector = SolarIcons.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(NuvioTokens.Icon.sm + NuvioTokens.Space.s2),
                tint = if (enabled) tokens.colors.textMuted else tokens.colors.borderDefault,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.platformTouchScroll().widthIn(min = 180.dp, max = 360.dp),
            containerColor = tokens.colors.surfacePopover,
            shape = tokens.shapes.compactCard,
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    modifier = Modifier.controllerFocusable(
                        id = "dropdown_item_$index",
                        zone = ControllerFocusZone.Overlay,
                        groupKey = "dropdown_items",
                        selectLabel = option.label,
                        onSelect = {
                            onSelected(option)
                            expanded = false
                        },
                    ),
                    text = {
                        Text(
                            text = option.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        if (option.key == selectedKey) {
                            Icon(
                                imageVector = SolarIcons.Check,
                                contentDescription = null,
                                tint = tokens.colors.accent,
                                modifier = Modifier.size(tokens.icons.md),
                            )
                        }
                    },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                )
            }
        }

        if (expanded) {
            // B closes the popup and returns to the chip.
            RegisterControllerHandler(
                key = "dropdown_menu",
                onBack = {
                    expanded = false
                    true
                },
            )
            LaunchedEffect(expanded, options) {
                if (!ControllerManager.isNavigationActive.value) return@LaunchedEffect
                delay(120)
                val selectedIndex = options.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
                ControllerFocusEngine.requestFocus("dropdown_item_$selectedIndex", triggerScroll = false)
            }
        }
    }
}

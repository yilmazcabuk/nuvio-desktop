package com.nuvio.app.features.addons

import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.generic_addon
import org.jetbrains.compose.resources.getString

val ManagedAddon.displayTitle: String
    get() = titleOrNull ?: runBlocking { getString(Res.string.generic_addon) }

data class AddonsUiState(
    val addons: List<ManagedAddon> = emptyList(),
)

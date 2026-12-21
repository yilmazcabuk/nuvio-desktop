package com.nuvio.app.features.home

import com.nuvio.app.core.i18n.localizedMediaTypeLabel
import com.nuvio.app.features.addons.AddonCatalog
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.displayTitle
import com.nuvio.app.features.servers.ServerCatalog
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.home_catalog_default_title
import org.jetbrains.compose.resources.getString

fun buildHomeCatalogDefinitions(addons: List<ManagedAddon>): List<HomeCatalogDefinition> =
    buildAddonHomeCatalogDefinitions(addons) { catalog ->
        runBlocking {
            getString(
                Res.string.home_catalog_default_title,
                catalog.name,
                localizedMediaTypeLabel(catalog.type),
            )
        }
    } + ServerCatalog.homeDefinitions()

internal fun buildAddonHomeCatalogDefinitions(
    addons: List<ManagedAddon>,
    formatTitle: (AddonCatalog) -> String,
): List<HomeCatalogDefinition> = defineHomeCatalogs(addons, { it.displayTitle }, formatTitle)

internal fun String.displayLabel(): String = localizedMediaTypeLabel(this)

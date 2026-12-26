package com.nuvio.app.features.plugins

internal fun openPluginSettings(scraperId: String, layoutJson: String): EditPluginSettings =
    pluginSettingsEditor(layoutJson, PluginStorage.loadScraperSettings(scraperId)) { payload ->
        PluginStorage.saveScraperSettings(scraperId, payload)
    }

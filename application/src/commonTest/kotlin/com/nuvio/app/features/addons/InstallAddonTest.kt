package com.nuvio.app.features.addons

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InstallAddonTest {
    private val manifest = AddonManifest(
        id = "tracker",
        name = "Tracker",
        description = "",
        version = "1",
        resources = listOf(AddonResource("player", listOf("movie"))),
        types = listOf("movie"),
        transportUrl = "https://host/manifest.json",
    )

    @Test
    fun trackingRequiresConsentAndRechecksWhetherProfileCanInstall() = runTest {
        var writable = true
        var downloads = 0
        val saved = mutableListOf<String>()
        val install = InstallAddon(
            canEdit = { writable },
            normalize = { it.trim() },
            installed = { it in saved },
            load = {
                downloads++
                manifest
            },
            save = { url, _ -> saved.add(url) },
            message = { it.name },
        )
        assertEquals(AddAddonResult.TrackingConsentRequired(manifest), install(manifest.transportUrl))
        writable = false
        assertEquals(AddAddonResult.Error("PrimaryProfileRequired"), install.confirmConsent(manifest))
        assertTrue(saved.isEmpty())
        writable = true
        assertEquals(AddAddonResult.Success(manifest), install.confirmConsent(manifest))
        assertEquals(AddAddonResult.Error("AlreadyInstalled"), install(manifest.transportUrl))
        assertEquals(listOf(manifest.transportUrl), saved)
        assertEquals(1, downloads)
    }
}

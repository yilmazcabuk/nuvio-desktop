package com.nuvio.app.features.profiles

import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileSlotMappingTest {
    @Test
    fun editingPreservesEveryWireFieldOfTheOtherProfiles() {
        val profile = NuvioProfile(
            id = "uuid", profileIndex = 3, name = "Cinema", avatarColorHex = "#452167",
            usesPrimaryAddons = true, usesPrimaryPlugins = true,
            avatarId = "avatar", avatarUrl = "https://example.test/avatar",
            profileBackgroundId = "sky", profileBackgroundUrl = "https://example.test/sky",
        )
        assertEquals(
            ProfilePushPayload(
                profileIndex = 3, name = "Cinema", avatarColorHex = "#452167",
                usesPrimaryAddons = true, usesPrimaryPlugins = true,
                avatarId = "avatar", avatarUrl = "https://example.test/avatar",
                profileBackgroundId = "sky", profileBackgroundUrl = "https://example.test/sky",
            ),
            profile.toSlot().toPayload(),
        )
    }
}

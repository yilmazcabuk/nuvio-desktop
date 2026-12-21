package com.nuvio.app.features.profiles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class ProfileWireModelsTest {
    @Test
    fun oldCacheFieldsSurviveProfileAndPinMapping() {
        val json = Json { encodeDefaults = true }
        val stored = json.decodeFromString<ProfileRecord>(
            """{"profile_index":2,"user_id":"owner","pin_enabled":true,"updated_at":"now","avatar_id":"a"}""",
        )
        val profile = NuvioProfile(
            profileIndex = 2,
            userId = "owner",
            pinEnabled = true,
            updatedAt = "now",
            avatarId = "a",
        )
        assertEquals(profile, stored.toDomain())
        assertEquals(stored, profile.toWire())
        assertEquals(
            PinVerifyResult(false, 30),
            json.decodeFromString<PinVerifyResponse>("""{"retry_after_seconds":30}""").toDomain(),
        )
    }
}

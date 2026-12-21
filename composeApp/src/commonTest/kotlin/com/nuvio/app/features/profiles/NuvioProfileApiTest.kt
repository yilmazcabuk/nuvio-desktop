package com.nuvio.app.features.profiles

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.features.membership.CosmeticEntitlements
import com.nuvio.app.features.membership.ProfileBackgroundRepository
import com.nuvio.app.features.membership.ProfileBackgroundSelection
import com.nuvio.app.features.membership.resolveProfileBackground
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NuvioProfileApiTest {
    private val server = ServerConfiguration(
        backendUrl = "http://localhost:8080",
        publishableKey = "",
        capabilities = ServerCapabilities(emailPasswordAuth = true, tvLogin = true),
        isCustom = true,
        discoveryVersion = 2,
        apiVersion = "v1",
    )

    @Test
    fun profilesAndLocksUseTheSameNativeEndpoint() = runTest {
        val api = NuvioProfileApi { method, path, body ->
            assertEquals("GET", method)
            assertEquals("/v1/profiles", path)
            assertNull(body)
            """[{"id":"uuid","profile_index":2,"name":"Test","pin_enabled":true,"avatar_id":"sky-ember"}]"""
        }
        val profile = api.profiles("owner").single()
        assertEquals("owner", profile.userId)
        assertEquals(2, profile.profileIndex)
        assertTrue(profile.pinEnabled)
        assertEquals("sky-ember", profile.avatarId)
        assertEquals(ProfileLockState(2, pinEnabled = true), api.locks().single())
    }

    @Test
    fun upsertIncludesExplicitNullsToClearExistingAssets() = runTest {
        val api = NuvioProfileApi { method, path, body ->
            assertEquals("PUT", method)
            assertEquals("/v1/profiles", path)
            val profile = requireNotNull(body).jsonObject.getValue("profiles").jsonArray.single().jsonObject
            assertEquals("2", profile.getValue("profile_index").jsonPrimitive.content)
            assertEquals(JsonNull, profile.getValue("avatar_url"))
            assertEquals(JsonNull, profile.getValue("profile_background_id"))
            assertEquals(JsonNull, profile.getValue("profile_background_url"))
            "[]"
        }
        api.upsert(ProfilePushPayload(2, "Test", "#1E88E5"))
    }

    @Test
    fun pinOperationsUseTheProfileSlotAndRespectServerLockouts() = runTest {
        val requests = mutableListOf<String>()
        val api = NuvioProfileApi { method, path, body ->
            requests += "$method $path $body"
            if (path.endsWith("/verify")) """{"unlocked":false,"retry_after_seconds":60}""" else ""
        }
        api.setPin(3, "4321", "1234")
        assertEquals(PinVerifyResult(false, 60), api.verifyPin(3, "1234"))
        api.clearPin(3, "4321")
        api.resetPin(3, "test")
        api.delete(3)
        assertEquals(
            listOf(
                """PUT /v1/profiles/3/pin {"new_pin":"4321","current_pin":"1234"}""",
                """POST /v1/profiles/3/pin/verify {"pin":"1234"}""",
                """POST /v1/profiles/3/pin/clear {"current_pin":"4321"}""",
                """POST /v1/profiles/3/pin/reset {"account_password":"test"}""",
                "DELETE /v1/profiles/3 null",
            ),
            requests,
        )
    }

    @Test
    fun nativeProfileCatalogsUsePublicStorageWithoutSupabaseMembership() {
        val avatar = Json.decodeFromString<AvatarRecord>(
            """{"id":"sky-ember","display_name":"Ember","storage_path":"sky/ember.png","category":"Sky"}""",
        ).toDomain()
        assertEquals("http://localhost:8080/v1/storage/avatars/sky/ember.png", server.avatarStorageUrl(avatar.storagePath))
        val legacy = server.copy(discoveryVersion = 1, apiVersion = null, publishableKey = "key")
        assertEquals(
            "http://localhost:8080/storage/v1/object/public/avatars/sky/ember.png",
            legacy.avatarStorageUrl(avatar.storagePath),
        )
        val background = ProfileBackgroundRepository.publicBackgrounds(
            server,
            """[{"id":"sky-ember","display_name":"Ember","storage_path":"sky/ember.jpg","asset_version":1}]""",
        ).single()
        assertEquals(
            "http://localhost:8080/v1/storage/membership-profile-backgrounds/sky/ember.jpg?v=1",
            background.publicImageUrl,
        )
        assertEquals(
            ProfileBackgroundSelection.Catalog(background.id),
            resolveProfileBackground(
                NuvioProfile(profileBackgroundId = background.id),
                CosmeticEntitlements.None,
                publicCatalog = server.isNuvioApi,
            ),
        )
    }
}

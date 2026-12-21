package com.nuvio.app.core.storage

import android.app.Application
import android.content.Context
import com.nuvio.app.features.collection.CollectionStorage
import com.nuvio.app.features.profiles.ProfilePinCacheStorage
import com.nuvio.app.features.streams.StreamBadgeSettingsStorage
import com.nuvio.app.features.watchprogress.ResumePromptStorage
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidPreferencesTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun readsAndWritesExistingMobileKeysWithoutChangingOtherProfiles() {
        val raw = context.getSharedPreferences("nuvio_collections", Context.MODE_PRIVATE)
        val key = ProfileScopedKey.of("collections_payload")
        val otherKey = ProfileScopedKey.of("collections_payload", 99)
        raw.edit().putString(key, "existing").putString(otherKey, "other").commit()
        CollectionStorage.initialize(context)

        assertEquals("existing", CollectionStorage.loadPayload())
        CollectionStorage.savePayload("updated")
        assertEquals("updated", raw.getString(key, null))
        assertEquals("other", raw.getString(otherKey, null))
        assertFalse(raw.contains(ProfileScopedKey.of("collections")))
    }

    @Test
    fun legacyBadgeMigrationUsesTheSeparateDebridStore() {
        val raw = context.getSharedPreferences("nuvio_debrid_settings", Context.MODE_PRIVATE)
        val key = ProfileScopedKey.of("debrid_stream_badge_rules")
        raw.edit().putString(key, "legacy").commit()
        StreamBadgeSettingsStorage.initialize(context)

        assertEquals("legacy", StreamBadgeSettingsStorage.loadLegacyDebridStreamBadgeRules())
        StreamBadgeSettingsStorage.clearLegacyDebridStreamBadgeRules()
        assertFalse(raw.contains(key))
    }

    @Test
    fun resumePromptPreservesBlankVideoIdsUntilExplicitlyCleared() {
        ResumePromptStorage.initialize(context)
        ResumePromptStorage.saveLastPlayerVideoId("")
        assertEquals("", ResumePromptStorage.loadLastPlayerVideoId())
        ResumePromptStorage.saveLastPlayerVideoId(null)
        assertNull(ResumePromptStorage.loadLastPlayerVideoId())
    }

    @Test
    fun pinCacheUsesItsExplicitProfileIndex() {
        val raw = context.getSharedPreferences("nuvio_profile_pin_cache", Context.MODE_PRIVATE)
        ProfilePinCacheStorage.initialize(context)
        ProfilePinCacheStorage.savePayload(2, "second")
        ProfilePinCacheStorage.savePayload(3, "third")
        ProfilePinCacheStorage.removePayload(2)
        assertFalse(raw.contains("profile_pin_cache_2"))
        assertEquals("third", raw.getString("profile_pin_cache_3", null))
    }
}

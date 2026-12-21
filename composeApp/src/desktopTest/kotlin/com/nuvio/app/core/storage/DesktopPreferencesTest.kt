package com.nuvio.app.core.storage

import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopPreferencesTest {
    @Test
    fun primitiveValuesAndEmptySetsStayDistinctFromMissingValues() = withStore { name, raw ->
        val preferences = PlatformPreferences(name)
        assertNull(preferences.getStringSet("providers"))
        assertNull(preferences.getBoolean("enabled"))
        assertNull(preferences.getInt("limit"))
        assertNull(preferences.getFloat("speed"))

        preferences.putStringSet("providers", emptySet())
        preferences.putBoolean("enabled", false)
        preferences.putInt("limit", 0)
        preferences.putFloat("speed", 1.25f)
        preferences.commitString("snapshot", "payload")
        raw.clearInMemory()

        assertEquals(emptySet(), raw.getStringSet("providers"))
        assertEquals(false, raw.getBoolean("enabled"))
        assertEquals(0, raw.getInt("limit"))
        assertEquals(1.25f, raw.getFloat("speed"))
        assertEquals("payload", raw.getString("snapshot"))
        preferences.removeAll(listOf("enabled", "limit"))
        preferences.commitString("snapshot", null)
        assertNull(raw.getBoolean("enabled"))
        assertNull(raw.getInt("limit"))
        assertNull(raw.getString("snapshot"))
        assertEquals(1.25f, raw.getFloat("speed"))
    }

    @Test
    fun existingDesktopPayloadKeysRemainScopedToTheActiveProfile() = withStore { name, raw ->
        val storage = object : ProfilePayloadStorage(name, "collections_payload", "collections") {}
        val currentKey = ProfileScopedKey.of("collections")
        val otherKey = ProfileScopedKey.of("collections", 99)
        val mobileKey = ProfileScopedKey.of("collections_payload")
        raw.putString(currentKey, "existing")
        raw.putString(otherKey, "other")
        raw.putString(mobileKey, "mobile")

        assertEquals("existing", storage.loadPayload())
        storage.savePayload("updated")
        assertEquals("updated", raw.getString(currentKey))
        assertEquals("other", raw.getString(otherKey))
        assertEquals("mobile", raw.getString(mobileKey))
    }

    private fun withStore(check: (String, DesktopStorage.Store) -> Unit) {
        val name = "preferences-test-${UUID.randomUUID()}"
        try {
            check(name, DesktopStorage.store(name))
        } finally {
            Files.deleteIfExists(DesktopStorage.rootDir.resolve("$name.properties"))
        }
    }
}

package com.nuvio.app.core.storage

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesktopStorageTest {
    @Test
    fun batch_round_trips_all_fields_and_skips_unchanged_snapshots() {
        val directory = Files.createTempDirectory("desktop-storage-batch-test")
        val file = directory.resolve("window.properties")
        try {
            val store = DesktopStorage.Store(file)
            store.putBoolean("maximized", true)
            val values = mapOf("x" to "-20.0", "y" to "0.0", "width" to "1280.0", "height" to "900.0")
            store.putStrings(values)
            val restored = DesktopStorage.Store(file)
            values.forEach { (key, value) -> assertEquals(value, restored.getString(key)) }
            assertEquals(true, restored.getBoolean("maximized"))
            val sentinel = FileTime.fromMillis(1_000L)
            Files.setLastModifiedTime(file, sentinel)
            restored.putStrings(values)
            assertEquals(sentinel, Files.getLastModifiedTime(file))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun unchanged_operations_do_not_rewrite_the_store() {
        val directory = Files.createTempDirectory("desktop-storage-test")
        val file = directory.resolve("preferences.properties")
        try {
            val store = DesktopStorage.Store(file)
            store.putString("key", "value")
            val sentinel = FileTime.fromMillis(1_000L)
            Files.setLastModifiedTime(file, sentinel)

            store.putString("key", "value")
            store.remove("missing")
            store.removeAll(listOf("also-missing"))

            assertEquals(sentinel, Files.getLastModifiedTime(file))

            store.putString("key", "updated")

            assertNotEquals(sentinel, Files.getLastModifiedTime(file))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun sensitive_keys_are_encrypted_on_disk_and_round_tripped_transparently() {
        val directory = Files.createTempDirectory("desktop-storage-secret-test")
        val file = directory.resolve("secrets.properties")
        val testCipher = object : SecretCipher {
            override fun protect(plaintext: String): String = "enc:test:${plaintext.reversed()}"
            override fun unprotect(stored: String): String =
                if (stored.startsWith("enc:test:")) stored.removePrefix("enc:test:").reversed() else stored
        }
        try {
            val store = DesktopStorage.Store(file, secretCipher = testCipher)
            store.putString("auth_token", "super-secret-value")
            store.putString("display_name", "plain-value")

            val rawContents = Files.readString(file)
            assertFalse(rawContents.contains("super-secret-value"))
            assertTrue(rawContents.contains("enc\\:test\\:") || rawContents.contains("enc:test:"))
            assertTrue(rawContents.contains("plain-value"))

            val reloaded = DesktopStorage.Store(file, secretCipher = testCipher)
            assertEquals("super-secret-value", reloaded.getString("auth_token"))
            assertEquals("plain-value", reloaded.getString("display_name"))

            // Writing the same secret again should not rewrite the file.
            val sentinel = FileTime.fromMillis(2_000L)
            Files.setLastModifiedTime(file, sentinel)
            reloaded.putString("auth_token", "super-secret-value")
            assertEquals(sentinel, Files.getLastModifiedTime(file))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun legacy_plaintext_sensitive_values_remain_readable() {
        val directory = Files.createTempDirectory("desktop-storage-legacy-test")
        val file = directory.resolve("legacy.properties")
        try {
            Files.writeString(file, "api_key=legacy-plain-key\n")
            val store = DesktopStorage.Store(file)
            assertEquals("legacy-plain-key", store.getString("api_key"))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }
}

package com.nuvio.app.core.storage

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.DesktopDevelopmentServer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Comparator
import java.util.Properties
import kotlin.io.path.exists

internal object DesktopStorage {
    private val json = Json { ignoreUnknownKeys = true }
    private val log = Logger.withTag("DesktopStorage")
    private val stores = mutableMapOf<String, Store>()

    val rootDir: Path by lazy {
        resolveAppDataDir().also { dir ->
            Files.createDirectories(dir)
        }
    }

    val cacheDir: Path by lazy {
        runCatching { resolveCacheDir().also { Files.createDirectories(it) } }
            .getOrElse {
                Paths.get(System.getProperty("java.io.tmpdir")).resolve("nuvio-cache")
                    .also { Files.createDirectories(it) }
            }
    }

    fun store(name: String): Store = synchronized(stores) {
        stores.getOrPut(name) { Store(rootDir.resolve("$name.properties")) }
    }

    fun wipe() {
        synchronized(stores) {
            stores.values.forEach(Store::clearInMemory)
            stores.clear()
        }
        if (!rootDir.exists()) return
        Files.walk(rootDir).use { stream ->
            stream
                .sorted(Comparator.reverseOrder())
                .filter { it != rootDir }
                .forEach { path -> runCatching { Files.deleteIfExists(path) } }
        }
    }

    private fun resolveAppDataDir(): Path =
        appDataPath("APPDATA", "Roaming")

    private fun resolveCacheDir(): Path =
        appDataPath("LOCALAPPDATA", "Local").resolve("Cache")

    private fun appDataPath(variable: String, fallback: String): Path {
        val root = System.getenv(variable)?.takeIf { it.isNotBlank() }?.let(Paths::get)
            ?: Paths.get(System.getProperty("user.home").orEmpty(), "AppData", fallback)
        return root.resolve(DesktopDevelopmentServer.directoryName)
    }

    internal class Store(
        private val file: Path,
        private val secretCipher: SecretCipher = DesktopSecretProtector.defaultCipher,
    ) {
        private val lock = Any()
        private val properties = Properties()
        private var loaded = false

        fun contains(key: String): Boolean = synchronized(lock) {
            ensureLoaded()
            properties.containsKey(key)
        }

        fun getString(key: String): String? = synchronized(lock) {
            ensureLoaded()
            val raw = properties.getProperty(key) ?: return@synchronized null
            if (DesktopSecretProtector.isSensitiveKey(key)) secretCipher.unprotect(raw) else raw
        }

        fun putString(key: String, value: String?) = synchronized(lock) {
            ensureLoaded()
            if (update(key, value)) persist()
        }

        fun putStrings(values: Map<String, String>) = synchronized(lock) {
            ensureLoaded()
            var changed = false
            values.forEach { (key, value) ->
                if (update(key, value)) changed = true
            }
            if (changed) persist()
        }

        private fun update(key: String, value: String?): Boolean =
            if (value == null) {
                properties.remove(key) != null
            } else if (DesktopSecretProtector.isSensitiveKey(key)) {
                val existingRaw = properties.getProperty(key)
                val existingPlain = existingRaw?.let(secretCipher::unprotect)
                if (existingPlain == value && existingRaw != null && (existingRaw != existingPlain || secretCipher.protect(value) == value)) {
                    false
                } else {
                    properties.setProperty(key, secretCipher.protect(value))
                    true
                }
            } else {
                properties.setProperty(key, value) != value
            }

        fun getBoolean(key: String): Boolean? =
            getString(key)?.toBooleanStrictOrNull()

        fun putBoolean(key: String, value: Boolean) {
            putString(key, value.toString())
        }

        fun getInt(key: String): Int? =
            getString(key)?.toIntOrNull()

        fun putInt(key: String, value: Int) {
            putString(key, value.toString())
        }

        fun getFloat(key: String): Float? =
            getString(key)?.toFloatOrNull()

        fun putFloat(key: String, value: Float) {
            putString(key, value.toString())
        }

        fun getStringSet(key: String): Set<String>? =
            getString(key)?.let { payload ->
                runCatching { json.decodeFromString<List<String>>(payload).toSet() }.getOrNull()
            }

        fun putStringSet(key: String, values: Set<String>) {
            putString(key, json.encodeToString(values.toList()))
        }

        fun remove(key: String) = synchronized(lock) {
            ensureLoaded()
            if (properties.remove(key) != null) persist()
        }

        /** Removes every key of this store. */
        fun clear() = synchronized(lock) {
            ensureLoaded()
            if (properties.isNotEmpty()) {
                properties.clear()
                persist()
            }
        }

        fun removeAll(keys: Iterable<String>) = synchronized(lock) {
            ensureLoaded()
            var changed = false
            keys.forEach { key ->
                if (properties.remove(key) != null) changed = true
            }
            if (changed) persist()
        }

        fun clearInMemory() = synchronized(lock) {
            properties.clear()
            loaded = false
        }

        private fun ensureLoaded() {
            if (loaded) return
            loaded = true
            properties.clear()
            if (!file.exists()) return
            runCatching {
                Files.newInputStream(file).use { input ->
                    properties.load(input)
                }
            }
        }

        private fun persist() {
            runCatching {
                DesktopCache.writeAtomically(file) { pending ->
                    Files.newOutputStream(pending).use { output ->
                        properties.store(output, "Nuvio desktop preferences")
                    }
                }
            }.onFailure { error -> log.w(error) { "could not save ${file.fileName}" } }
        }
    }
}

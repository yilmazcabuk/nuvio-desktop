package com.nuvio.app.core.auth

import com.nuvio.app.core.storage.DesktopCache
import com.nuvio.app.core.storage.DesktopStorage
import com.sun.jna.platform.win32.Crypt32Util
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.HexFormat

internal actual object AuthStorage {
    private val store get() = DesktopStorage.store("nuvio_auth")
    private val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

    actual fun loadAnonymousUserId(): String? =
        store.getString("anonymous_user_id")

    actual fun saveAnonymousUserId(userId: String) {
        store.putString("anonymous_user_id", userId)
    }

    actual fun clearAnonymousUserId() {
        store.remove("anonymous_user_id")
    }

    actual fun loadFlag(key: String): Boolean =
        store.getBoolean(key) == true

    actual fun saveFlag(key: String, value: Boolean) {
        store.putBoolean(key, value)
    }

    private fun sessionFile(backendUrl: String): Path {
        val digest = MessageDigest.getInstance("SHA-256").digest(backendUrl.encodeToByteArray())
        return DesktopStorage.rootDir.resolve("session-${HexFormat.of().formatHex(digest)}")
    }

    actual fun loadNuvioSession(backendUrl: String): String? {
        val file = sessionFile(backendUrl)
        if (!Files.exists(file)) return null
        val bytes = Files.readAllBytes(file)
        return (if (windows) Crypt32Util.cryptUnprotectData(bytes) else bytes).decodeToString()
    }

    actual fun saveNuvioSession(backendUrl: String, value: String?) {
        val file = sessionFile(backendUrl)
        if (value == null) {
            Files.deleteIfExists(file)
            return
        }
        val bytes = value.encodeToByteArray()
        DesktopCache.writeAtomically(file) { pending ->
            if (windows) {
                Files.write(pending, Crypt32Util.cryptProtectData(bytes))
            } else {
                Files.setPosixFilePermissions(pending, PosixFilePermissions.fromString("rw-------"))
                Files.write(pending, bytes)
            }
        }
    }
}

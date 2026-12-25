package com.nuvio.app.core.storage

import co.touchlab.kermit.Logger
import com.sun.jna.platform.win32.Crypt32Util
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.util.Base64
import java.util.Locale

internal interface SecretCipher {
    fun protect(plaintext: String): String
    fun unprotect(stored: String): String
}

internal object DesktopSecretProtector {
    internal const val DPAPI_PREFIX = "enc:dpapi:v1:"

    private val log = Logger.withTag("DesktopSecretProtector")
    private val sensitiveKeyFragments = listOf(
        "token",
        "secret",
        "password",
        "api_key",
        "apikey",
        "credential",
        "session",
        "cookie",
        "passphrase",
        "auth_key",
        "private_key",
        "access_key",
        "refresh_key",
    )

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win")

    val defaultCipher: SecretCipher = if (isWindows) WindowsDpapiSecretCipher else NoOpSecretCipher

    fun isSensitiveKey(key: String): Boolean {
        val normalized = key.lowercase(Locale.ROOT)
        return sensitiveKeyFragments.any { fragment -> normalized.contains(fragment) }
    }

    fun applyOwnerOnlyPermissions(path: Path, isDirectory: Boolean = false) {
        runCatching {
            val view = Files.getFileAttributeView(path, PosixFileAttributeView::class.java) ?: return
            val perms = if (isDirectory) {
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE,
                )
            } else {
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                )
            }
            view.setPermissions(perms)
        }.onFailure { error ->
            log.w(error) { "Could not apply owner-only permissions to ${path.fileName}" }
        }
    }

    private object NoOpSecretCipher : SecretCipher {
        override fun protect(plaintext: String): String = plaintext
        override fun unprotect(stored: String): String = stored
    }

    private object WindowsDpapiSecretCipher : SecretCipher {
        override fun protect(plaintext: String): String {
            if (plaintext.startsWith(DPAPI_PREFIX)) return plaintext
            return runCatching {
                val encrypted = Crypt32Util.cryptProtectData(plaintext.toByteArray(StandardCharsets.UTF_8))
                DPAPI_PREFIX + Base64.getEncoder().encodeToString(encrypted)
            }.onFailure { error ->
                log.w(error) { "DPAPI encryption failed; falling back to raw storage" }
            }.getOrDefault(plaintext)
        }

        override fun unprotect(stored: String): String {
            if (!stored.startsWith(DPAPI_PREFIX)) return stored
            val payload = stored.removePrefix(DPAPI_PREFIX)
            return runCatching {
                val decoded = Base64.getDecoder().decode(payload)
                String(Crypt32Util.cryptUnprotectData(decoded), StandardCharsets.UTF_8)
            }.onFailure { error ->
                log.w(error) { "DPAPI decryption failed" }
            }.getOrDefault(stored)
        }
    }
}

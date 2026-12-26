package com.nuvio.app.core.storage

import co.touchlab.kermit.Logger
import com.sun.jna.platform.win32.Crypt32Util
import java.nio.charset.StandardCharsets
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

    val defaultCipher: SecretCipher = WindowsDpapiSecretCipher

    fun isSensitiveKey(key: String): Boolean {
        val normalized = key.lowercase(Locale.ROOT)
        return sensitiveKeyFragments.any { fragment -> normalized.contains(fragment) }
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

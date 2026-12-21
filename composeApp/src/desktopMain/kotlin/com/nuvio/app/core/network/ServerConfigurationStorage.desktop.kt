package com.nuvio.app.core.network

import com.nuvio.app.core.storage.DesktopStorage

internal actual object ServerConfigurationStorage {
    private val store get() = DesktopStorage.store("server_configuration")
    private const val customEnabledKey = "custom_enabled"
    private const val backendUrlKey = "backend_url"
    private const val publishableKey = "publishable_key"
    private const val emailPasswordAuthKey = "email_password_auth"
    private const val tvLoginKey = "tv_login"
    private const val watchPartyKey = "watch_party"
    private const val signupEnabledKey = "signup_enabled"
    private const val voiceChatKey = "voice_chat"
    private const val discoveryUrlKey = "discovery_url"
    private const val discoveryVersionKey = "discovery_version"
    private const val apiVersionKey = "api_version"

    actual fun loadCustom(): ServerConfiguration? = loadCustom(store)

    internal fun loadCustom(store: DesktopStorage.Store): ServerConfiguration? {
        if (store.getBoolean(customEnabledKey) != true) return null
        return ServerConfiguration(
            backendUrl = store.getString(backendUrlKey)?.trim().orEmpty(),
            publishableKey = store.getString(publishableKey)?.trim().orEmpty(),
            capabilities = ServerCapabilities(
                emailPasswordAuth = store.getBoolean(emailPasswordAuthKey) ?: false,
                tvLogin = store.getBoolean(tvLoginKey) ?: false,
                watchParty = store.getBoolean(watchPartyKey) ?: false,
                signupEnabled = store.getBoolean(signupEnabledKey) ?: true,
                voiceChat = store.getBoolean(voiceChatKey) ?: false,
            ),
            isCustom = true,
            discoveryUrl = store.getString(discoveryUrlKey),
            discoveryVersion = store.getInt(discoveryVersionKey) ?: 1,
            apiVersion = store.getString(apiVersionKey),
        ).takeIf { it.validationFailure() == null }
    }

    actual fun saveCustom(configuration: ServerConfiguration): Boolean = saveCustom(configuration, store)

    internal fun saveCustom(configuration: ServerConfiguration, store: DesktopStorage.Store): Boolean {
        store.putBoolean(customEnabledKey, true)
        store.putString(backendUrlKey, configuration.backendUrl)
        store.putString(publishableKey, configuration.publishableKey)
        store.putBoolean(emailPasswordAuthKey, configuration.capabilities.emailPasswordAuth)
        store.putBoolean(tvLoginKey, configuration.capabilities.tvLogin)
        store.putBoolean(watchPartyKey, configuration.capabilities.watchParty)
        store.putBoolean(signupEnabledKey, configuration.capabilities.signupEnabled)
        store.putBoolean(voiceChatKey, configuration.capabilities.voiceChat)
        store.putString(discoveryUrlKey, configuration.discoveryUrl)
        store.putInt(discoveryVersionKey, configuration.discoveryVersion)
        store.putString(apiVersionKey, configuration.apiVersion)
        return true
    }

    actual fun useOfficial(): Boolean = useOfficial(store)

    internal fun useOfficial(store: DesktopStorage.Store): Boolean {
        store.removeAll(
            listOf(
                customEnabledKey,
                backendUrlKey,
                publishableKey,
                emailPasswordAuthKey,
                tvLoginKey,
                watchPartyKey,
                signupEnabledKey,
                voiceChatKey,
                discoveryUrlKey,
                discoveryVersionKey,
                apiVersionKey,
            ),
        )
        return true
    }
}

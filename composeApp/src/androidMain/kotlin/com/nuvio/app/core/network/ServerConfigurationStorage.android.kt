package com.nuvio.app.core.network

import android.content.Context
import android.content.SharedPreferences

internal actual object ServerConfigurationStorage {
    private const val preferencesName = "server_configuration"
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

    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    }

    actual fun loadCustom(): ServerConfiguration? {
        val values = preferences ?: return null
        if (!values.getBoolean(customEnabledKey, false)) return null
        return ServerConfiguration(
            backendUrl = values.getString(backendUrlKey, null)?.trim().orEmpty(),
            publishableKey = values.getString(publishableKey, null)?.trim().orEmpty(),
            capabilities = ServerCapabilities(
                emailPasswordAuth = values.getBoolean(emailPasswordAuthKey, false),
                tvLogin = values.getBoolean(tvLoginKey, false),
                watchParty = values.getBoolean(watchPartyKey, false),
                signupEnabled = values.getBoolean(signupEnabledKey, true),
                voiceChat = values.getBoolean(voiceChatKey, false),
            ),
            isCustom = true,
            discoveryUrl = values.getString(discoveryUrlKey, null),
            discoveryVersion = values.getInt(discoveryVersionKey, 1),
            apiVersion = values.getString(apiVersionKey, null),
        ).takeIf { it.validationFailure() == null }
    }

    actual fun saveCustom(configuration: ServerConfiguration): Boolean =
        preferences
            ?.edit()
            ?.putBoolean(customEnabledKey, true)
            ?.putString(backendUrlKey, configuration.backendUrl)
            ?.putString(publishableKey, configuration.publishableKey)
            ?.putBoolean(emailPasswordAuthKey, configuration.capabilities.emailPasswordAuth)
            ?.putBoolean(tvLoginKey, configuration.capabilities.tvLogin)
            ?.putBoolean(watchPartyKey, configuration.capabilities.watchParty)
            ?.putBoolean(signupEnabledKey, configuration.capabilities.signupEnabled)
            ?.putBoolean(voiceChatKey, configuration.capabilities.voiceChat)
            ?.putString(discoveryUrlKey, configuration.discoveryUrl)
            ?.putInt(discoveryVersionKey, configuration.discoveryVersion)
            ?.putString(apiVersionKey, configuration.apiVersion)
            ?.commit() == true

    actual fun useOfficial(): Boolean = preferences?.edit()?.clear()?.commit() == true
}

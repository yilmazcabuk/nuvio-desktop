package com.nuvio.app.core.network

import platform.Foundation.NSUserDefaults

internal actual object ServerConfigurationStorage {
    private const val customEnabledKey = "server_custom_enabled"
    private const val backendUrlKey = "server_backend_url"
    private const val publishableKey = "server_publishable_key"
    private const val emailPasswordAuthKey = "server_email_password_auth"
    private const val tvLoginKey = "server_tv_login"
    private const val watchPartyKey = "server_watch_party"
    private const val signupEnabledKey = "server_signup_enabled"
    private const val voiceChatKey = "server_voice_chat"
    private const val discoveryUrlKey = "server_discovery_url"
    private const val discoveryVersionKey = "server_discovery_version"
    private const val apiVersionKey = "server_api_version"

    actual fun loadCustom(): ServerConfiguration? {
        val values = NSUserDefaults.standardUserDefaults
        if (!values.boolForKey(customEnabledKey)) return null
        return ServerConfiguration(
            backendUrl = values.stringForKey(backendUrlKey)?.trim().orEmpty(),
            publishableKey = values.stringForKey(publishableKey)?.trim().orEmpty(),
            capabilities = ServerCapabilities(
                emailPasswordAuth = values.boolForKey(emailPasswordAuthKey),
                tvLogin = values.boolForKey(tvLoginKey),
                watchParty = values.boolForKey(watchPartyKey),
                signupEnabled = values.objectForKey(signupEnabledKey) == null || values.boolForKey(signupEnabledKey),
                voiceChat = values.boolForKey(voiceChatKey),
            ),
            isCustom = true,
            discoveryUrl = values.stringForKey(discoveryUrlKey),
            discoveryVersion = if (values.objectForKey(discoveryVersionKey) == null) 1
                else values.integerForKey(discoveryVersionKey).toInt(),
            apiVersion = values.stringForKey(apiVersionKey),
        ).takeIf { it.validationFailure() == null }
    }

    actual fun saveCustom(configuration: ServerConfiguration): Boolean {
        val values = NSUserDefaults.standardUserDefaults
        values.setBool(true, forKey = customEnabledKey)
        values.setObject(configuration.backendUrl, forKey = backendUrlKey)
        values.setObject(configuration.publishableKey, forKey = publishableKey)
        values.setBool(configuration.capabilities.emailPasswordAuth, forKey = emailPasswordAuthKey)
        values.setBool(configuration.capabilities.tvLogin, forKey = tvLoginKey)
        values.setBool(configuration.capabilities.watchParty, forKey = watchPartyKey)
        values.setBool(configuration.capabilities.signupEnabled, forKey = signupEnabledKey)
        values.setBool(configuration.capabilities.voiceChat, forKey = voiceChatKey)
        values.setObject(configuration.discoveryUrl, forKey = discoveryUrlKey)
        values.setInteger(configuration.discoveryVersion.toLong(), forKey = discoveryVersionKey)
        values.setObject(configuration.apiVersion, forKey = apiVersionKey)
        return values.synchronize()
    }

    actual fun useOfficial(): Boolean {
        val values = NSUserDefaults.standardUserDefaults
        values.removeObjectForKey(customEnabledKey)
        values.removeObjectForKey(backendUrlKey)
        values.removeObjectForKey(publishableKey)
        values.removeObjectForKey(emailPasswordAuthKey)
        values.removeObjectForKey(tvLoginKey)
        values.removeObjectForKey(watchPartyKey)
        values.removeObjectForKey(signupEnabledKey)
        values.removeObjectForKey(voiceChatKey)
        values.removeObjectForKey(discoveryUrlKey)
        values.removeObjectForKey(discoveryVersionKey)
        values.removeObjectForKey(apiVersionKey)
        return values.synchronize()
    }
}

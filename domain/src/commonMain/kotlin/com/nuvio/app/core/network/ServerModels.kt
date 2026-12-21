package com.nuvio.app.core.network

data class ServerCapabilities(
    val emailPasswordAuth: Boolean,
    val tvLogin: Boolean,
    val watchParty: Boolean = false,
    val signupEnabled: Boolean = true,
    val voiceChat: Boolean = false,
)

data class ServerConfiguration(
    val backendUrl: String,
    val publishableKey: String,
    val capabilities: ServerCapabilities,
    val isCustom: Boolean,
    val discoveryUrl: String? = null,
    val fallbackBackendUrl: String? = null,
    val discoveryVersion: Int = 1,
    val apiVersion: String? = null,
) {
    val isNuvioApi: Boolean
        get() = discoveryVersion == 2 && apiVersion == "v1"

    val isSecure: Boolean
        get() = backendUrl.startsWith("https://", ignoreCase = true)
}

enum class ServerDiscoveryFailure {
    InvalidUrl,
    OfficialServer,
    ConnectionFailed,
    HttpError,
    ResponseTooLarge,
    InvalidDocument,
    UnsupportedVersion,
    WrongService,
    NotSelfHosted,
    MissingConfiguration,
    UnsupportedAuthentication,
}

fun ServerConfiguration.validationFailure(): ServerDiscoveryFailure? = when {
    discoveryVersion != 1 && !isNuvioApi -> ServerDiscoveryFailure.UnsupportedVersion
    backendUrl.isBlank() || (discoveryVersion == 1 && publishableKey.isBlank()) ->
        ServerDiscoveryFailure.MissingConfiguration
    !capabilities.emailPasswordAuth -> ServerDiscoveryFailure.UnsupportedAuthentication
    else -> null
}

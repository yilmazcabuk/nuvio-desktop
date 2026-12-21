package com.nuvio.app.core.auth

import com.nuvio.app.core.auth.application.RegisterDevice
import co.touchlab.kermit.Logger
import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.sync.SyncClientIdentity
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.TimeSource

internal data class DeviceClientMetadata(
    val clientName: String,
    val deviceName: String,
    val platform: String,
)

internal expect fun currentDeviceClientMetadata(): DeviceClientMetadata

object DeviceSessionRegistration {
    private val log = Logger.withTag("DeviceSessionRegistration")
    private val registration = RegisterDevice(
        auth = { AuthRepository.state.value },
        registeredAtSignIn = { ServerConfigurationRepository.active.value.isNuvioApi },
        markNow = { TimeSource.Monotonic.markNow() },
        register = {
            val metadata = currentDeviceClientMetadata()
            val params = buildDeviceRegistrationParams(
                installationId = SyncClientIdentity.currentClientId(),
                clientVersion = AppVersionConfig.VERSION_NAME,
                metadata = metadata,
            )
            SupabaseProvider.client.postgrest.rpc("register_current_device", params)
        },
        onFailure = { error -> log.w(error) { "Device session registration failed" } },
    )

    suspend fun registerIfAuthenticated(force: Boolean = false): Boolean =
        registration.registerIfAuthenticated(force)
}

internal fun buildDeviceRegistrationParams(
    installationId: String,
    clientVersion: String,
    metadata: DeviceClientMetadata,
): JsonObject = buildJsonObject {
    put("p_installation_id", installationId)
    put("p_client_name", metadata.clientName)
    put("p_client_version", clientVersion)
    put("p_platform", metadata.platform)
    put("p_device_name", metadata.deviceName)
}

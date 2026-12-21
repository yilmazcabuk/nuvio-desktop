package com.nuvio.app.features.settings

import com.nuvio.app.features.servers.ServerConnection
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.servers.silo.SiloCode
import com.nuvio.app.features.servers.silo.SiloProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

internal fun createSiloSignInFlow(
    provider: SiloProvider,
    scope: CoroutineScope,
    onConnected: (ServerConnection) -> Unit,
) = SiloSignInFlow(
    provider = SiloAuthorization(
        findServer = provider::findServer,
        startCode = provider::startCode,
        pollCode = provider::pollCode,
        cancelCode = provider::cancelCode,
        passwordSignIn = provider::passwordSignIn,
        checkUsable = provider::checkUsable,
        profiles = provider::profiles,
        verifyPin = provider::verifyPin,
        connect = { server, tokens, profile, pin, count ->
            ServerRepository.connect(provider) { provider.signIn(server, tokens, profile, pin, count) }
        },
        abandon = provider::abandon,
        signInProblem = { SiloProvider.signInProblem(it) },
    ),
    cleanup = CleanupScope,
    scope = scope,
    onConnected = onConnected,
    clock = { Clock.System.now().toEpochMilliseconds() },
    pending = PendingSiloCode(),
)

/** Runs the server calls that end an unfinished sign-in, which must outlive the sheet that started them. */
private val CleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** A code still waiting for approval, kept so it survives the app being closed while the browser is open. */
private class PendingSiloCode : SiloCodeStore {
    override fun load(): SavedSiloCode? = runCatching {
        ServerStorage.read(KEY)?.let { json.decodeFromString(Wire.serializer(), it) }?.let { wire ->
            SavedSiloCode(
                address = wire.address,
                code = SiloCode(
                    deviceCode = wire.deviceCode,
                    userCode = wire.userCode,
                    link = wire.link,
                    linkWithCode = wire.linkWithCode,
                    expiresAtMs = wire.expiresAtMs,
                    serverExpiresAt = wire.serverExpiresAt,
                    pollEveryMs = wire.pollEveryMs,
                ),
            )
        }
    }.getOrNull()

    override fun save(address: String, code: SiloCode) {
        val wire = Wire(
            address = address,
            deviceCode = code.deviceCode,
            userCode = code.userCode,
            link = code.link,
            linkWithCode = code.linkWithCode,
            expiresAtMs = code.expiresAtMs,
            serverExpiresAt = code.serverExpiresAt,
            pollEveryMs = code.pollEveryMs,
        )
        runCatching { ServerStorage.write(KEY, json.encodeToString(Wire.serializer(), wire)) }
    }

    override fun clear() {
        runCatching { ServerStorage.write(KEY, null) }
    }

    @Serializable
    private class Wire(
        val address: String,
        val deviceCode: String,
        val userCode: String,
        val link: String,
        val linkWithCode: String,
        val expiresAtMs: Long,
        val serverExpiresAt: String? = null,
        val pollEveryMs: Long,
    )

    private companion object {
        const val KEY = "silo.pending_sign_in"
        val json = Json { ignoreUnknownKeys = true }
    }
}

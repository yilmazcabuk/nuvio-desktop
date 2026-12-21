package com.nuvio.app.features.settings

import com.nuvio.app.features.servers.ServerConnection
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.servers.plex.PlexPin
import com.nuvio.app.features.servers.plex.PlexProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

internal fun createPlexSignInFlow(
    provider: PlexProvider,
    scope: CoroutineScope,
    onConnected: (ServerConnection) -> Unit,
) = PlexSignInFlow(
    provider = PlexAuthorization(
        startPin = provider.account::startPin,
        authPage = provider.account::authPage,
        checkPin = provider.account::checkPin,
        account = provider.account::account,
        homeUsers = provider.account::homeUsers,
        servers = provider.account::servers,
        reach = provider::reach,
        switchUser = provider.account::switchUser,
        serverFor = provider::serverFor,
        connect = { server, account -> ServerRepository.connect(provider) { provider.signIn(server, account) } },
    ),
    scope = scope,
    onConnected = onConnected,
    clock = { Clock.System.now().toEpochMilliseconds() },
    pending = PendingPlexPin(),
)

/** The browser sign-in still waiting for approval, kept so it survives the app being closed while the browser is open. */
private class PendingPlexPin : PlexPinStore {
    override fun load(): PlexPin? = runCatching {
        ServerStorage.read(KEY)?.let { json.decodeFromString(Saved.serializer(), it) }
            ?.let { PlexPin(it.id, it.code, it.expiresAtMs, strong = true) }
    }.getOrNull()

    override fun save(pin: PlexPin) {
        runCatching {
            ServerStorage.write(KEY, json.encodeToString(Saved.serializer(), Saved(pin.id, pin.code, pin.expiresAtMs)))
        }
    }

    override fun clear() {
        runCatching { ServerStorage.write(KEY, null) }
    }

    @Serializable
    private class Saved(val id: Long, val code: String, val expiresAtMs: Long)

    private companion object {
        const val KEY = "plex.pending_sign_in"
        val json = Json { ignoreUnknownKeys = true }
    }
}

package com.nuvio.app.features.servers.plex

/**
 * A plex.tv sign-in code: a short one is typed at plex.tv/link on another device, a long one is approved in the browser
 * on this device.
 */
class PlexPin(
    val id: Long,
    val code: String,
    val expiresAtMs: Long,
    val strong: Boolean,
) {
    override fun toString(): String = "PlexPin(id=$id)"
}

sealed interface PlexPinStatus {
    data object Waiting : PlexPinStatus
    data object Expired : PlexPinStatus
    class Linked(val accountToken: String) : PlexPinStatus {
        override fun toString(): String = "Linked"
    }
}

/** A signed-in Plex account or Plex Home user, with its own token. */
class PlexAccount(
    val token: String,
    val id: String,
    val uuid: String,
    val name: String
) {
    override fun toString(): String = "PlexAccount(id=$id)"
}

enum class PlexReach { LOCAL, REMOTE, RELAY, OFFLINE }

/** One address of a server as plex.tv lists it. */
data class PlexAddress(
    val uri: String,
    val local: Boolean,
    val relay: Boolean
)

class PlexServer(
    val machineId: String,
    val name: String,
    val owned: Boolean,
    val accessToken: String,
    val addresses: List<PlexAddress>,
    val reach: PlexReach = PlexReach.OFFLINE,
    /** The best address that answered: internet first, then home network, then Plex Relay. */
    val address: String? = null
) {
    fun reached(reach: PlexReach, address: String?) =
        PlexServer(machineId, name, owned, accessToken, addresses, reach, address)

    override fun toString(): String = "PlexServer(machineId=$machineId, reach=$reach)"
}

class PlexHomeUser(
    val id: String,
    val uuid: String,
    val name: String,
    val hasPin: Boolean,
    val admin: Boolean,
    val restricted: Boolean
) {
    override fun toString(): String = "PlexHomeUser(id=$id)"
}

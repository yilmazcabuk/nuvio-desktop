package com.nuvio.app.features.servers.silo

/** Why a Silo sign-in was refused, when the server said so. */
enum class SiloSignInProblem { NOT_SILO, TEMPORARY_PASSWORD, PASSWORD_SIGN_IN_OFF, TOO_MANY_TRIES }

/** A Silo server found at an address, with the ways it lets a device sign in. */
class SiloServer(
    val address: String,
    val serverId: String,
    val name: String,
    val passwordSignIn: Boolean,
    val codeSignIn: Boolean,
    val cancelsCodes: Boolean
) {
    override fun toString(): String = "SiloServer(serverId=$serverId)"
}

/** A sign-in code, approved on another device at [link]. */
class SiloCode(
    val deviceCode: String,
    val userCode: String,
    val link: String,
    val linkWithCode: String,
    val expiresAtMs: Long,
    val serverExpiresAt: String?,
    val pollEveryMs: Long
) {
    override fun toString(): String = "SiloCode(expiresAtMs=$expiresAtMs)"

    /** Silo's eight digit codes read best in two groups of four. */
    val shownCode: String
        get() = userCode.filter(Char::isDigit).let { digits ->
            if (digits.length == 8) "${digits.take(4)} ${digits.drop(4)}" else userCode
        }
}

sealed interface SiloCodeStatus {
    /** [expiresAtMs] moves later while someone has the code open. */
    data class Waiting(val opened: Boolean, val expiresAtMs: Long, val pollAfterMs: Long) : SiloCodeStatus

    class Approved(val tokens: SiloTokens) : SiloCodeStatus {
        override fun toString(): String = "Approved"
    }

    data class Ended(val reason: SiloCodeEnd) : SiloCodeStatus
}

enum class SiloCodeEnd { EXPIRED, DENIED, CANCELED, USED }

class SiloTokens(
    val access: String,
    val refresh: String,
    val issuedAtMs: Long,
    val accessExpiresAtMs: Long,
    val userId: String,
    val userName: String,
    val passwordChangeNeeded: Boolean
) {
    override fun toString(): String = "SiloTokens(userId=$userId)"
}

data class SiloProfile(
    val id: String,
    val name: String,
    val hasPin: Boolean,
    val isChild: Boolean,
    val isPrimary: Boolean
)

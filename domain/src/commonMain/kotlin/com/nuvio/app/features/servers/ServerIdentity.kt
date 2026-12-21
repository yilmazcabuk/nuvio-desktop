package com.nuvio.app.features.servers

enum class ServerMediaKind(val contentType: String) {
    MOVIE("movie"),
    SERIES("series"),
    COLLECTION("collection"),
    MIXED("mixed");

    companion object {
        fun fromContentType(type: String?): ServerMediaKind? = when (type?.trim()?.lowercase()) {
            "movie", "film" -> MOVIE
            "series", "show", "tv" -> SERIES
            else -> null
        }
    }
}

data class ServerItemRef(
    val connectionId: String,
    val itemId: String,
) {
    fun encode(): String = "$PREFIX$connectionId:${itemId.escapeSegment()}"

    companion object {
        private const val PREFIX = "srv1:"

        fun isServerId(id: String?): Boolean = id?.startsWith(PREFIX) == true

        fun parse(id: String?): ServerItemRef? {
            if (id == null || !id.startsWith(PREFIX)) return null
            val body = id.removePrefix(PREFIX)
            val separator = body.indexOf(':')
            if (separator <= 0 || separator == body.lastIndex) return null
            val itemId = body.substring(separator + 1).unescapeSegment() ?: return null
            return ServerItemRef(connectionId = body.substring(0, separator), itemId = itemId)
        }
    }
}

private fun String.escapeSegment(): String = replace("%", "%25").replace(":", "%3A")

private fun String.unescapeSegment(): String? {
    if (':' in this) return null
    return replace("%3A", ":", ignoreCase = true).replace("%25", "%")
}

data class ServerPlaybackTarget(
    val item: ServerItemRef,
    val mediaSourceId: String?,
)

data class ServerPage<T>(
    val items: List<T>,
    val totalCount: Int?,
)

data class ServerUserState(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val played: Boolean,
    val lastPlayedEpochMs: Long?,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String? = null,
)

data class ServerCandidate(
    val target: ServerPlaybackTarget,
    val title: String,
    val description: String?,
    val filename: String?,
    val sizeBytes: Long?,
)

data class ServerPlaybackRequest(
    val target: ServerPlaybackTarget,
    val capabilities: ServerPlayerCapabilities,
    val audioStreamIndex: Int? = null,
    val subtitleStreamIndex: Int? = null,
)

data class ServerPlayerCapabilities(
    val directPlayAll: Boolean,
    val allowDirectPlay: Boolean = true,
)

data class ServerTrack(
    val index: Int,
    val label: String,
    val language: String?,
    val selected: Boolean,
)

enum class ServerPlaybackEventType {
    START,
    PROGRESS,
    PAUSE,
    RESUME,
    STOP,
}

data class ServerPlaybackEvent(
    val type: ServerPlaybackEventType,
    val positionMs: Long,
    val isPaused: Boolean,
)

enum class ServerFailure {
    AUTH_REQUIRED,
    FORBIDDEN,
    UNREACHABLE,
    UNSUPPORTED,
    NOT_FOUND,
    INCOMPLETE,
    REMOTE_PLAYBACK_BLOCKED,
    FAILED,
}

class ServerException(
    val failure: ServerFailure,
    message: String? = null,
) : Exception(message ?: failure.name)

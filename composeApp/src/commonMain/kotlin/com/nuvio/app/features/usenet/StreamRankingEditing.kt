package com.nuvio.app.features.usenet

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The file format NuvioTV exports and imports, so a profile moves between the apps unchanged. */
@Serializable
private data class RankingExport(
    val format: String = FORMAT,
    val version: Int = 1,
    @Serializable(with = StreamRankingProfileSerializer::class)
    val profile: StreamRankingProfile,
) {
    companion object {
        const val FORMAT = "nuvio.stream-ranking"
    }
}

private const val MAX_IMPORT_CHARS = 60_000

private val json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

fun StreamRankingEditing.exportJson(profile: StreamRankingProfile): String = json.encodeToString(RankingExport.serializer(), RankingExport(profile = profile))

/** A profile from an exported file's text; throws [IllegalArgumentException] when it is not a valid one. */
fun StreamRankingEditing.importJson(text: String): StreamRankingProfile {
    require(text.length <= MAX_IMPORT_CHARS) { "The profile is too large" }
    val export = runCatching { json.decodeFromString(RankingExport.serializer(), text.trim()) }
        .getOrElse { throw IllegalArgumentException("This is not a Nuvio sorting profile") }
    require(export.format == RankingExport.FORMAT && export.version == 1) { "This is not a Nuvio sorting profile" }
    export.profile.validate()
    return export.profile
}

package com.nuvio.app.features.streams

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Normalizes `behaviorHints.clearKeys` to `kid:key,kid:key` in lowercase hex. Accepts a `{kid: key}`
 * object, a `[{kid, k}]` array or a `kid:key,kid:key` string; each side is hex (UUID dashes allowed)
 * or base64/base64url and must be 16 bytes. Invalid pairs are dropped, null when none is left.
 * The keys are secret: never log them.
 */
fun JsonElement?.toStreamClearKeys(): String? {
    val pairs: List<Pair<String?, String?>> = when (this) {
        is JsonPrimitive -> return contentOrNull.normalizedStreamClearKeys()
        is JsonObject -> entries.map { (kid, key) -> kid to (key as? JsonPrimitive)?.contentOrNull }
        is JsonArray -> mapNotNull { entry ->
            (entry as? JsonObject)?.let {
                (it["kid"] as? JsonPrimitive)?.contentOrNull to (it["k"] as? JsonPrimitive)?.contentOrNull
            }
        }
        else -> return null
    }
    return pairs.normalizedStreamClearKeys()
}

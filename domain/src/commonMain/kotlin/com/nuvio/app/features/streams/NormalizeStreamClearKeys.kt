package com.nuvio.app.features.streams

import kotlin.io.encoding.Base64

/** Drop malformed entries and normalize 16-byte values to lowercase hex. Never log the result. */
fun String?.normalizedStreamClearKeys(): String? =
    orEmpty().split(',', ';').map {
        it.substringBefore(':', "") to it.substringAfter(':', "")
    }.normalizedStreamClearKeys()

fun List<Pair<String?, String?>>.normalizedStreamClearKeys(): String? {
    return this
        .mapNotNull { (kid, key) -> clearKeyHex(kid)?.let { k -> clearKeyHex(key)?.let { v -> "$k:$v" } } }
        .distinct()
        .joinToString(",")
        .ifEmpty { null }
}

private val clearKeyBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

private fun clearKeyHex(value: String?): String? {
    val text = value?.trim().orEmpty()
    val hex = text.replace("-", "")
    if (hex.length == 32 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return hex.lowercase()
    val bytes = runCatching { clearKeyBase64.decode(text.replace('+', '-').replace('/', '_')) }.getOrNull()
    return bytes?.takeIf { it.size == 16 }?.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}

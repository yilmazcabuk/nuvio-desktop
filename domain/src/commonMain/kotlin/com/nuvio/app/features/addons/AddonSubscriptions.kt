package com.nuvio.app.features.addons

data class AddonSubscription(val url: String, val name: String? = null, val enabled: Boolean? = null)

fun List<ManagedAddon>.mergeSubscriptions(incoming: List<AddonSubscription>): List<ManagedAddon> {
    val existing = associateBy(ManagedAddon::manifestUrl)
    return incoming.distinctBy(AddonSubscription::url).map { row ->
        existing[row.url].toPendingAddon(row.url, row.name?.takeIf(String::isNotBlank), row.enabled)
    }
}

private fun ManagedAddon?.toPendingAddon(
    manifestUrl: String,
    userSetName: String? = null,
    enabled: Boolean? = null,
): ManagedAddon =
    when {
        this == null -> ManagedAddon(
            manifestUrl = manifestUrl,
            isRefreshing = enabled ?: true,
            userSetName = userSetName,
            enabled = enabled ?: true,
        )
        manifest != null -> copy(
            manifestUrl = manifestUrl,
            isRefreshing = false,
            userSetName = userSetName ?: this.userSetName,
            enabled = enabled ?: this.enabled,
        )
        isRefreshing -> copy(
            manifestUrl = manifestUrl,
            userSetName = userSetName ?: this.userSetName,
            enabled = enabled ?: this.enabled,
        )
        else -> copy(
            manifestUrl = manifestUrl,
            isRefreshing = enabled ?: this.enabled,
            errorMessage = null,
            userSetName = userSetName ?: this.userSetName,
            enabled = enabled ?: this.enabled,
        )
    }

fun dedupeManifestUrls(urls: List<String>): List<String> =
    urls.map(::ensureManifestSuffix).distinct()

fun ensureManifestSuffix(url: String): String {
    val path = url.substringBefore("?").trimEnd('/')
    val query = url.substringAfter("?", "")
    val withSuffix = if (path.endsWith("/manifest.json")) path else "$path/manifest.json"
    val manifestUrl = if (query.isEmpty()) withSuffix else "$withSuffix?$query"
    return manifestUrl.encodeUnsafeHttpUrlCharacters()
}

fun normalizeAddonManifestUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    require(trimmed.isNotEmpty())

    val normalizedScheme = when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("stremio://") -> "https://${trimmed.removePrefix("stremio://")}"
        else -> "https://$trimmed"
    }

    return ensureManifestSuffix(normalizedScheme.substringBefore("#"))
}

fun String.encodeAddonPathSegment(): String =
    buildString {
        encodeToByteArray().forEach { byte ->
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (
                char in 'a'..'z' ||
                char in 'A'..'Z' ||
                char in '0'..'9' ||
                char == '-' ||
                char == '_' ||
                char == '.' ||
                char == '~'
            ) {
                append(char)
            } else {
                append('%')
                append(ADDON_URL_HEX[value shr 4])
                append(ADDON_URL_HEX[value and 0x0F])
            }
        }
    }

private const val ADDON_URL_HEX = "0123456789ABCDEF"

fun String.encodeUnsafeHttpUrlCharacters(): String =
    buildString(length) {
        this@encodeUnsafeHttpUrlCharacters.forEach { char ->
            when (char) {
                ' ' -> append("%20")
                '"' -> append("%22")
                '<' -> append("%3C")
                '>' -> append("%3E")
                '\\' -> append("%5C")
                '^' -> append("%5E")
                '`' -> append("%60")
                '{' -> append("%7B")
                '|' -> append("%7C")
                '}' -> append("%7D")
                else -> {
                    if (char.code <= 0x1F || char.code == 0x7F) {
                        char.toString().encodeToByteArray().forEach { byte ->
                            val value = byte.toInt() and 0xFF
                            append('%')
                            append(ADDON_URL_HEX[value shr 4])
                            append(ADDON_URL_HEX[value and 0x0F])
                        }
                    } else {
                        append(char)
                    }
                }
            }
        }
    }

package com.nuvio.app.features.tmdb

fun normalizeMetaType(type: String): String =
    when (type.trim().lowercase()) {
        "series", "tv", "show", "tvshow" -> "tv"
        else -> "movie"
    }

fun normalizeTmdbLanguage(language: String?): String {
    val raw = language
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.replace('_', '-')
        ?: return "en"
    val parts = raw.split("-")
    val normalized = if (parts.size == 2) {
        "${parts[0].lowercase()}-${parts[1].uppercase()}"
    } else {
        raw.lowercase()
    }
    return when (normalized) {
        "es-419" -> "es-MX"
        else -> normalized
    }
}

private const val TMDB_TALK_GENRE_ID = 10767
private val TALK_SHOW_HOST_CHARACTER_REGEX = Regex("\\b(co-?)?host(s|ess)?\\b", RegexOption.IGNORE_CASE)

fun isTalkShowGuestAppearance(genreIds: List<Int>, character: String?): Boolean {
    if (genreIds.none { it == TMDB_TALK_GENRE_ID }) return false
    return character?.let { TALK_SHOW_HOST_CHARACTER_REGEX.containsMatchIn(it) } != true
}

fun containsCjkOrHangul(text: String): Boolean {
    return text.any { ch ->
        ch in '\u3040'..'\u30FF' ||  // Hiragana + Katakana
            ch in '\u4E00'..'\u9FFF' ||  // CJK Unified Ideographs
            ch in '\u3400'..'\u4DBF' ||  // CJK Extension A
            ch in '\uAC00'..'\uD7AF' ||  // Hangul Syllables
            ch in '\u1100'..'\u11FF' ||  // Hangul Jamo
            ch in '\u3130'..'\u318F'     // Hangul Compatibility Jamo
    }
}

fun resolvePersonName(
    localizedName: String?,
    originalName: String?,
    fallbackEnglishName: String? = null,
    preferredLanguage: String,
): String? {
    val name = localizedName?.trim()?.takeIf { it.isNotBlank() }
    val original = originalName?.trim()?.takeIf { it.isNotBlank() }
    val fallback = fallbackEnglishName?.trim()?.takeIf { it.isNotBlank() }

    if (name == null) return original ?: fallback
    val lang = preferredLanguage.lowercase()

    if (lang.startsWith("ja") || lang.startsWith("ko") || lang.startsWith("zh")) {
        return name
    }

    if (!containsCjkOrHangul(name)) {
        return name
    }

    if (original != null && !containsCjkOrHangul(original)) {
        return original
    }

    if (fallback != null && !containsCjkOrHangul(fallback)) {
        return fallback
    }

    return fallback ?: original ?: name
}

fun personNameNeedsEnglishFallback(name: String?, originalName: String?): Boolean {
    return !name.isNullOrBlank() &&
        containsCjkOrHangul(name) &&
        (originalName.isNullOrBlank() || containsCjkOrHangul(originalName))
}

fun resolvedPersonDisplayName(
    localizedName: String?,
    originalName: String?,
    personId: Int?,
    preferredLanguage: String,
    englishFallbackNames: Map<Int, String>,
): String? = resolvePersonName(
    localizedName = localizedName,
    originalName = originalName,
    fallbackEnglishName = personId?.let { englishFallbackNames[it] },
    preferredLanguage = preferredLanguage,
)?.takeIf { it.isNotBlank() }

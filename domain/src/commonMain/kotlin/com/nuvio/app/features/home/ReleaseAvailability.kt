package com.nuvio.app.features.home

private val yearRegex = Regex("""\b(19|20)\d{2}\b""")

fun MetaPreview.isUnreleased(
    todayIsoDate: String,
    nowEpochMs: Long,
    isEpisodeReleaseAired: (String, Long) -> Boolean?,
): Boolean {
    rawReleaseDate
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { rawReleased ->
            isEpisodeReleaseAired(rawReleased, nowEpochMs)?.let { hasAired ->
                return !hasAired
            }
        }

    val info = releaseInfo ?: return false
    isEpisodeReleaseAired(info.trim(), nowEpochMs)?.let { hasAired ->
        return !hasAired
    }

    val releaseYear = yearRegex.find(info)?.value?.toIntOrNull() ?: return false
    val currentYear = todayIsoDate.take(4).toIntOrNull() ?: return false
    return releaseYear > currentYear
}

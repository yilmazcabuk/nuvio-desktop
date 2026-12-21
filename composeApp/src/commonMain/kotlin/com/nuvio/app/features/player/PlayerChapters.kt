package com.nuvio.app.features.player

/** iOS exposes MPV values as strings. Other bridges can supply typed properties. */
internal fun mpvChapters(property: (String) -> String?): List<PlayerChapter> =
    mpvChapters(
        count = property("chapter-list/count")?.trim()?.toIntOrNull() ?: 0,
        time = { property(it)?.trim()?.toDoubleOrNull() },
        title = { property(it)?.trim() },
    )

internal fun mpvChapters(
    count: Int,
    time: (String) -> Double?,
    title: (String) -> String?,
): List<PlayerChapter> =
    (0 until count).mapNotNull { i ->
        val seconds = time("chapter-list/$i/time") ?: return@mapNotNull null
        PlayerChapter(
            startMs = (seconds * 1000.0).toLong(),
            title = title("chapter-list/$i/title")?.takeIf { it.isNotBlank() },
        )
    }

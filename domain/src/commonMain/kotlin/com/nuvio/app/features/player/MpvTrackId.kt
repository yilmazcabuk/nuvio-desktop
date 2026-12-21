package com.nuvio.app.features.player

/** MPV exposes a logical index separately from its native track ID. */
fun resolveMpvTrackId(
    index: Int,
    count: Int,
    indexAt: (Int) -> Int,
    idAt: (Int) -> String,
    fallbackToOneBasedId: Boolean = false,
): Int? {
    for (position in 0 until count) {
        if (indexAt(position) == index) idAt(position).toIntOrNull()?.let { return it }
    }
    if (index !in 0 until count) return null
    return idAt(index).toIntOrNull() ?: if (fallbackToOneBasedId) index + 1 else null
}

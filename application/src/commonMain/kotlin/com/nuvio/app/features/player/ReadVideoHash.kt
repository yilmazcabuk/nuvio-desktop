package com.nuvio.app.features.player

/** Reads exactly two ranges. Adapters reject unsupported ranges and incomplete responses. */
fun readVideoHash(
    fileSize: Long?,
    readChunk: (offset: Long, length: Int) -> ByteArray?,
): Pair<String, Long>? {
    val size = OpenSubtitlesHash.CHUNK_BYTES
    if (fileSize == null || fileSize < 2L * size) return null
    val head = readChunk(0, size)?.takeIf { it.size == size } ?: return null
    val tail = readChunk(fileSize - size, size) ?: return null
    val hash = OpenSubtitlesHash.calculate(fileSize, head, tail) ?: return null
    return hash to fileSize
}

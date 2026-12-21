package com.nuvio.app.features.player

/** OpenSubtitles identifies the video by length and the first and last 64 KiB. */
object OpenSubtitlesHash {
    const val CHUNK_BYTES = 64 * 1024

    fun calculate(fileSize: Long, head: ByteArray, tail: ByteArray): String? {
        if (fileSize < 2L * CHUNK_BYTES || head.size != CHUNK_BYTES || tail.size != CHUNK_BYTES) return null
        return (fileSize + chunkSum(head) + chunkSum(tail)).toULong().toString(16).padStart(16, '0')
    }

    private fun chunkSum(bytes: ByteArray): Long {
        var sum = 0L
        for (offset in bytes.indices step 8) {
            var word = 0L
            for (index in 0..7) {
                word = word or ((bytes[offset + index].toLong() and 0xff) shl (index * 8))
            }
            sum += word
        }
        return sum
    }
}

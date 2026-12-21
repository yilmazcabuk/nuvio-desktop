package com.nuvio.app.features.mdblist

import kotlin.time.Instant

class MdbListDecodingException : Exception("MDBList returned an incomplete response")

private val MdbListLocalTimestamp = Regex(
    """^(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?$""",
)

fun mdbListTimestamp(value: String): Long = runCatching { Instant.parse(value).toEpochMilliseconds() }
    .recoverCatching { Instant.parse(mdbListUtcInstant(value)).toEpochMilliseconds() }
    .getOrElse { throw MdbListDecodingException() }

private fun mdbListUtcInstant(value: String): String {
    val match = MdbListLocalTimestamp.matchEntire(value.trim()) ?: throw MdbListDecodingException()
    val fraction = match.groupValues[3]
    val fractionPart = if (fraction.isEmpty()) "" else ".${fraction.padEnd(9, '0')}"
    return "${match.groupValues[1]}T${match.groupValues[2]}${fractionPart}Z"
}

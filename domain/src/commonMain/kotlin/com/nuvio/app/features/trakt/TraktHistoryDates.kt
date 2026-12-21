package com.nuvio.app.features.trakt

fun epochMsToTraktIso(epochMs: Long): String {
    val totalSeconds = epochMs.coerceAtLeast(0L) / 1000L
    val second = (totalSeconds % 60).toInt()
    val minute = ((totalSeconds / 60) % 60).toInt()
    val hour = ((totalSeconds / 3600) % 24).toInt()
    var days = (totalSeconds / 86400).toInt()

    var year = 1970
    while (true) {
        val daysInYear = if (isLeapYear(year)) 366 else 365
        if (days < daysInYear) break
        days -= daysInYear
        year += 1
    }

    val monthDays = if (isLeapYear(year)) {
        intArrayOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    } else {
        intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    }
    var monthIndex = 0
    while (monthIndex < monthDays.size && days >= monthDays[monthIndex]) {
        days -= monthDays[monthIndex]
        monthIndex += 1
    }
    val month = monthIndex + 1
    val day = days + 1

    return "${year.pad4()}-${month.pad2()}-${day.pad2()}T${hour.pad2()}:${minute.pad2()}:${second.pad2()}.000Z"
}

private fun isLeapYear(year: Int): Boolean =
    (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

private fun Int.pad2(): String = if (this < 10) "0$this" else "$this"
private fun Int.pad4(): String = toString().padStart(4, '0')

fun rankedTraktTimestamp(parsedTime: Long?, fallbackIndex: Int, now: () -> Long): Long =
    parsedTime ?: now() - fallbackIndex * 1_000L

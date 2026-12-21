package com.nuvio.app.features.calendar

import com.nuvio.app.core.time.isoDateFromEpochDay
import com.nuvio.app.core.time.isoEpochDay

data class CalendarMonth(val year: Int, val month: Int) : Comparable<CalendarMonth> {
    val index: Int get() = year * 12 + month - 1
    val firstDay: Long get() = isoEpochDay("${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-01")
    val length: Int get() = (plus(1).firstDay - firstDay).toInt()

    fun plus(months: Int): CalendarMonth = fromIndex(index + months)

    override fun compareTo(other: CalendarMonth): Int = index.compareTo(other.index)

    companion object {
        fun fromIndex(index: Int): CalendarMonth = CalendarMonth(index.floorDiv(12), index.mod(12) + 1)

        fun of(epochDay: Long): CalendarMonth {
            val date = isoDateFromEpochDay(epochDay)
            return CalendarMonth(date.substring(0, 4).toInt(), date.substring(5, 7).toInt())
        }
    }
}

fun isoDayOfWeek(epochDay: Long): Int = (epochDay + 3).mod(7L).toInt() + 1

fun nextCalendarDayWithEpisodes(daysByDate: Map<Long, CalendarDay>, after: Long): Long? =
    daysByDate.keys.filter { it > after }.minOrNull()

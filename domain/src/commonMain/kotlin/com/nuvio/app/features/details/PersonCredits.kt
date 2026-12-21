package com.nuvio.app.features.details

import com.nuvio.app.core.time.parseIsoCalendarDate
import com.nuvio.app.features.home.MetaPreview

class PersonCredits(movieCredits: List<MetaPreview>, tvCredits: List<MetaPreview>) {
    private val all = (movieCredits + tvCredits).distinctBy { it.id }
    val count: Int get() = all.size
    val firstYear: Int? get() = all.mapNotNull { it.rawReleaseDate?.take(4)?.toIntOrNull() }.minOrNull()
    fun popular() = all.sortedByDescending { it.popularity ?: 0.0 }
    fun released(today: String) = all.filter { credit ->
        credit.rawReleaseDate?.let { it <= today } == true
    }.sortedByDescending { it.rawReleaseDate }
    fun upcoming(today: String) = all.filter { credit ->
        credit.rawReleaseDate?.let { it > today } == true
    }.sortedBy { it.rawReleaseDate }
}

fun personAge(birthday: String, deathday: String?, today: String): Int? {
    val birth = parseIsoCalendarDate(birthday) ?: return null
    val end = parseIsoCalendarDate(deathday ?: today) ?: return null
    if (end < birth) return null
    val years = end.take(4).toInt() - birth.take(4).toInt()
    return if (end.substring(5) < birth.substring(5)) years - 1 else years
}

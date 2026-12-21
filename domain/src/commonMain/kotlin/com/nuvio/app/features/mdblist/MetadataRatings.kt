package com.nuvio.app.features.mdblist

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaExternalRating

private val imdbRegex = Regex("tt\\d+")

fun MetaDetails.mdbListRatingId(fallbackItemId: String, active: Boolean, providers: List<String>): String? {
    if (!active || providers.isEmpty()) return null
    return listOfNotNull(id, fallbackItemId, imdbId).firstNotNullOfOrNull { value -> imdbRegex.find(value)?.value }
}

fun toMdbListMediaType(metaType: String): String {
    val normalized = metaType.trim().lowercase()
    return if (normalized == "movie") "movie" else "show"
}

fun selectRatings(ratings: List<MetaExternalRating>, providers: List<String>): List<MetaExternalRating> =
    providers.mapNotNull { provider -> ratings.firstOrNull { it.source == provider } }

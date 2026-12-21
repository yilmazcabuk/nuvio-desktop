package com.nuvio.app.features.player

data class ParentalGuideResult(
    val nudity: String? = null,
    val violence: String? = null,
    val profanity: String? = null,
    val alcohol: String? = null,
    val frightening: String? = null,
)

data class SeverityVotes(val severityLevel: String, val voteCount: Int)

fun parentalSeverity(breakdowns: List<SeverityVotes>): String? {
    val dominant = breakdowns
        .filter { it.severityLevel.lowercase() != "none" }
        .maxByOrNull { it.voteCount }
    val noneVotes = breakdowns
        .firstOrNull { it.severityLevel.lowercase() == "none" }
        ?.voteCount ?: 0

    if (dominant == null || dominant.voteCount <= noneVotes) return null
    return dominant.severityLevel.lowercase()
}

fun ParentalGuideResult.rankedWarnings(): List<Pair<String, String>> {
    val severityOrder = mapOf(
        "severe" to 0,
        "moderate" to 1,
        "mild" to 2,
    )

    return listOfNotNull(
        nudity?.let { "nudity" to it },
        violence?.let { "violence" to it },
        profanity?.let { "profanity" to it },
        alcohol?.let { "alcohol" to it },
        frightening?.let { "frightening" to it },
    )
        .sortedBy { severityOrder[it.second.lowercase()] ?: 3 }
}

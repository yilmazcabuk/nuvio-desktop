package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaPerson

data class TmdbCreditPerson(
    val id: Int?,
    val name: String?,
    val originalName: String? = null,
    val photo: String? = null,
    val job: String? = null,
    val character: String? = null,
)

data class TmdbPeople(
    val creators: List<TmdbCreditPerson>,
    val cast: List<TmdbCreditPerson>,
    val crew: List<TmdbCreditPerson>,
) {
    fun needsEnglishNames(language: String): Boolean {
        if (language.startsWith("en") || isCjkLanguage(language)) return false
        return sequenceOf(cast, crew, creators).flatten().any { personNameNeedsEnglishFallback(it.name, it.originalName) }
    }

    fun englishNamesById(): Map<Int, String> = buildMap {
        for (member in sequenceOf(cast, crew, creators).flatten()) {
            val id = member.id ?: continue
            val name = member.name?.trim()?.takeIf(String::isNotBlank) ?: continue
            put(id, name)
        }
    }

    fun resolve(
        mediaType: String,
        language: String,
        englishNames: Map<Int, String>,
        creatorLabel: String,
        directorLabel: String,
        writerLabel: String,
    ): TmdbResolvedPeople {
        fun TmdbCreditPerson.resolve(role: String?): MetaPerson? {
            val displayName = resolvedPersonDisplayName(name, originalName, id, language, englishNames) ?: return null
            return MetaPerson(displayName, role, photo, id)
        }

        val directors = if (mediaType == "tv") {
            creators.mapNotNull { it.resolve(creatorLabel) }
        } else {
            crew.filter { it.job.equals("Director", ignoreCase = true) }.mapNotNull { it.resolve(directorLabel) }
        }
        val writers = if (directors.isNotEmpty()) emptyList() else crew
            .filter { member ->
                val job = member.job?.lowercase().orEmpty()
                "writer" in job || "screenplay" in job
            }
            .mapNotNull { it.resolve(writerLabel) }

        val performers = cast.mapNotNull { it.resolve(it.character?.trim()?.takeIf(String::isNotBlank)) }
        return TmdbResolvedPeople(
            people = (directors + writers + performers).dedupePeople(),
            directors = directors.map { it.name }.distinct(),
            writers = writers.map { it.name }.distinct(),
        )
    }
}

data class TmdbResolvedPeople(
    val people: List<MetaPerson>,
    val directors: List<String>,
    val writers: List<String>,
)

internal fun isCjkLanguage(language: String): Boolean =
    language.startsWith("ja") || language.startsWith("ko") || language.startsWith("zh")

private fun List<MetaPerson>.dedupePeople(): List<MetaPerson> {
    val merged = linkedMapOf<String, MetaPerson>()
    forEach { person ->
        val key = person.name.lowercase() + "|" + person.role.orEmpty().lowercase()
        val existing = merged[key]
        merged[key] = if (existing == null) {
            person
        } else {
            existing.copy(photo = existing.photo ?: person.photo)
        }
    }
    return merged.values.toList()
}

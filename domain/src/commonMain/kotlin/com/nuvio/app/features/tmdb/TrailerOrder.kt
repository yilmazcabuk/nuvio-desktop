package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaTrailer

fun orderedTrailers(
    allVideos: List<MetaTrailer>,
    language: String,
    trailerLabel: String,
): List<MetaTrailer> {
    val preferredLang = language.substringBefore('-').lowercase()

    val byCategory = linkedMapOf<String, MutableList<MetaTrailer>>()
    allVideos
        .asSequence()
        .filter { trailer ->
            trailer.site.equals("YouTube", ignoreCase = true) && trailer.key.isNotBlank()
        }
        .distinctBy { it.key }
        .forEach { trailer ->
            byCategory.getOrPut(
                trailer.type.ifBlank { trailerLabel },
            ) { mutableListOf() }
                .add(trailer)
        }

    byCategory.values.forEach { trailers ->
        trailers.sortWith(
            compareBy<MetaTrailer> {
                when {
                    it.seasonNumber != null -> 0
                    else -> 1
                }
            }
                .thenByDescending { it.seasonNumber ?: Int.MIN_VALUE }
                .thenBy {
                    val lang = it.iso6391?.trim()?.lowercase()
                    when {
                        lang == preferredLang -> 0
                        lang == "en" -> 1
                        else -> 2
                    }
                }
                .thenByDescending { it.official }
                .thenByDescending { it.publishedAt.orEmpty() }
        )
    }

    val sortedCategories = byCategory.keys.sortedWith(
        compareBy<String> { category ->
            when {
                category.equals(
                    trailerLabel,
                    ignoreCase = true,
                ) -> 0
                byCategory[category].orEmpty().any { it.official } -> 1
                else -> 2
            }
        }.thenBy { it.lowercase() }
    )

    return sortedCategories.flatMap { byCategory[it].orEmpty() }
}

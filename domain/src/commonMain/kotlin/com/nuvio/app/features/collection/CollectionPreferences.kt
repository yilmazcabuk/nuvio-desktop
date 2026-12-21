package com.nuvio.app.features.collection

enum class FolderViewMode {
    TABBED_GRID,
    ROWS,
    FOLLOW_LAYOUT;

    companion object {
        fun fromString(value: String): FolderViewMode =
            when {
                value.equals(FOLLOW_LAYOUT.name, ignoreCase = true) -> FOLLOW_LAYOUT
                value.equals(ROWS.name, ignoreCase = true) -> ROWS
                value.equals(TABBED_GRID.name, ignoreCase = true) -> TABBED_GRID
                else -> TABBED_GRID
            }
    }
}

enum class TmdbCollectionSort(val value: String) {
    ORIGINAL("original"),
    POPULAR_DESC("popularity.desc"),
    VOTE_AVERAGE_DESC("vote_average.desc"),
    VOTE_COUNT_DESC("vote_count.desc"),
    RELEASE_DATE_DESC("primary_release_date.desc"),
    FIRST_AIR_DATE_DESC("first_air_date.desc"),
}

enum class TraktListSort(val value: String) {
    RANK("rank"),
    ADDED("added"),
    TITLE("title"),
    RELEASED("released"),
    RUNTIME("runtime"),
    POPULARITY("popularity"),
    PERCENTAGE("percentage"),
    VOTES("votes");

    companion object {
        fun normalize(value: String?): String {
            val raw = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.value == raw }?.value ?: RANK.value
        }
    }
}

enum class TraktSortHow(val value: String) {
    ASC("asc"),
    DESC("desc");

    companion object {
        fun normalize(value: String?): String {
            val raw = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.value == raw }?.value ?: ASC.value
        }
    }
}

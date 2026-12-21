package com.nuvio.app.features.mdblist

import com.nuvio.app.features.trakt.EpisodeMappingEntry

/** Episode numbering of one show, translated between the addon and MDBList (TMDB). */
class MdbListEpisodeMapping private constructor(
    private val addonByTmdb: Map<Pair<Int, Int>, EpisodeMappingEntry>,
    private val tmdbByAddon: Map<Pair<Int, Int>, EpisodeMappingEntry>,
    private val tmdbByVideoId: Map<String, EpisodeMappingEntry>,
) {
    /** False when both sides split the show the same way and episodes keep their numbers. */
    val remaps: Boolean
        get() = addonByTmdb.isNotEmpty() || tmdbByAddon.isNotEmpty()

    /** The addon's episode for TMDB [season]/[episode], or null when it has no match. */
    fun toAddon(season: Int, episode: Int): EpisodeMappingEntry? = addonByTmdb[season to episode]

    /** TMDB's episode for the addon's [season]/[episode], or null when it has no match. */
    fun toTmdb(season: Int, episode: Int, videoId: String? = null): EpisodeMappingEntry? =
        videoId?.takeIf(String::isNotBlank)?.let(tmdbByVideoId::get) ?: tmdbByAddon[season to episode]

    companion object {
        val Unchanged = MdbListEpisodeMapping(emptyMap(), emptyMap(), emptyMap())

        fun between(addonEpisodes: List<EpisodeMappingEntry>, tmdbEpisodes: List<EpisodeMappingEntry>): MdbListEpisodeMapping {
            val addon = addonEpisodes.ordered()
            val tmdb = tmdbEpisodes.ordered()
            val tmdbByAddonEpisode = addon.matchedIn(tmdb)
            return MdbListEpisodeMapping(
                addonByTmdb = tmdb.matchedIn(addon).mapKeys { (episode, _) -> episode.season to episode.episode },
                tmdbByAddon = tmdbByAddonEpisode.mapKeys { (episode, _) -> episode.season to episode.episode },
                tmdbByVideoId = tmdbByAddonEpisode.mapNotNull { (episode, match) -> episode.videoId?.let { it to match } }.toMap(),
            )
        }

        private fun List<EpisodeMappingEntry>.ordered() =
            distinctBy { it.season to it.episode }.sortedWith(compareBy(EpisodeMappingEntry::season, EpisodeMappingEntry::episode))

        /** Each episode's match in [target]: its title when exactly one target episode has it, else its position. */
        private fun List<EpisodeMappingEntry>.matchedIn(target: List<EpisodeMappingEntry>): Map<EpisodeMappingEntry, EpisodeMappingEntry> {
            val targetByTitle = target.groupBy { normalizedTitle(it.title) }
            return withIndex().mapNotNull { (index, episode) ->
                val title = normalizedTitle(episode.title)
                val match = targetByTitle[title]?.singleOrNull()?.takeIf { isUsefulTitle(title) }
                    ?: target.getOrNull(index) ?: return@mapNotNull null
                episode to match
            }.toMap(linkedMapOf())
        }

        private fun normalizedTitle(title: String?): String =
            title.orEmpty().lowercase().replace(NON_ALPHANUMERIC, " ").trim().replace(COLLAPSED_SPACES, " ")

        private fun isUsefulTitle(title: String): Boolean = title.isNotBlank() && !GENERIC_TITLE.matches(title)

        private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
        private val COLLAPSED_SPACES = Regex("\\s+")
        private val GENERIC_TITLE = Regex("(episode|ep|e) \\d+")
    }
}

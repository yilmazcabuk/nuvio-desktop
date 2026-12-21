package com.nuvio.app.features.shuffle

/** Owned by a single synchronized caller. Selections persist across renders until playback or visit changes. */
class ShuffleSessions<T : Any> {
    private data class Key(
        val profileId: Int,
        val contentId: String,
        val surface: ShuffleSurface,
        val includeWatched: Boolean
    )

    private class Session<T : Any> {
        var picker: ShufflePool<T>? = null
        var selected: T? = null
        var current: Pair<Int, Int>? = null
        var visit: Long = 0
    }

    private val sessions = linkedMapOf<Key, Session<T>>()

    fun select(
        profileId: Int,
        contentId: String,
        picker: ShufflePool<T>,
        includeWatched: Boolean,
        surface: ShuffleSurface,
        current: Pair<Int, Int>? = null,
        visit: Long = 0,
        preferredVideoId: String? = null
    ): T? {
        val key = Key(profileId, contentId, surface, includeWatched)
        val session = sessions.remove(key) ?: Session<T>()
        sessions[key] = session
        while (sessions.size > 96) sessions.remove(sessions.keys.first())
        picker.inheritHistoryFrom(session.picker)
        if (current != null && (session.picker == null || session.current != current)) picker.recordPlayed(current)
        session.picker = picker
        if (session.current != current || session.visit != visit) session.selected = null
        session.current = current
        session.visit = visit
        session.selected = session.selected?.let { picker.find(picker.videoIdOf(it), includeWatched, current) }
            ?: preferredVideoId?.let { picker.find(it, includeWatched, current) }
            ?: picker.pick(includeWatched, current, consumeSelection = surface != ShuffleSurface.PLAYBACK || current == null)
        return session.selected
    }

    fun clear() = sessions.clear()

    fun clearSelection(profileId: Int, contentId: String, surface: ShuffleSurface) {
        sessions.filterKeys {
            it.profileId == profileId && it.contentId == contentId && it.surface == surface
        }.values.forEach { it.selected = null }
    }
}

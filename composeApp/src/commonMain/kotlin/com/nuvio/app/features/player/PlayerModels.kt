package com.nuvio.app.features.player

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class PlayerLaunch(
    val profileId: Int,
    val title: String,
    val sourceUrl: String,
    val sourceAudioUrl: String? = null,
    val sourceHeaders: Map<String, String> = emptyMap(),
    val sourceResponseHeaders: Map<String, String> = emptyMap(),
    val externalSubtitles: List<com.nuvio.app.features.streams.StreamSubtitle> = emptyList(),
    val streamType: String? = null,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val streamTitle: String,
    val streamSubtitle: String? = null,
    val bingeGroup: String? = null,
    val pauseDescription: String? = null,
    val providerName: String,
    val providerAddonId: String? = null,
    val contentType: String? = null,
    val videoId: String? = null,
    val parentMetaId: String,
    val parentMetaType: String,
    val torrentInfoHash: String? = null,
    val torrentFileIdx: Int? = null,
    val torrentFilename: String? = null,
    val torrentTrackers: List<String> = emptyList(),
    val initialPositionMs: Long = 0L,
    val initialProgressFraction: Float? = null,
    val contentLanguage: String? = null,
    val subtitleExtras: SubtitleRequestExtras? = null,
    val sourceFilename: String? = null,
    val stream: com.nuvio.app.features.streams.StreamItem? = null,
    /** The source was taken from the reuse-last-link cache, not picked fresh from add-ons. */
    val sourceFromLinkCache: Boolean = false,
    /** The source was picked by auto source selection (or reused from the link cache). */
    val sourceAutoSelected: Boolean = false,
)

object PlayerLaunchStore {
    /**
     * Hard cap on the launches kept in memory. A launch carries the whole playback payload
     * (headers, subtitles, stream metadata), so only the most recent ones are retained.
     */
    private const val MAX_LAUNCHES = 8

    /**
     * How long a launch stays readable after the player screen went away. A configuration
     * change disposes and recreates the composition and the player re-reads its launch from
     * the store, so the payload has to outlive the disposal by a small margin.
     */
    private const val EXITED_LAUNCH_GRACE_MS = 30_000L

    private val exitClock = TimeSource.Monotonic

    private var nextLaunchId = 1L
    private val launches = mutableMapOf<Long, LaunchEntry>()

    private data class LaunchEntry(
        val launch: PlayerLaunch,
        /** Set once the player screen for this launch is gone. */
        val exitedAt: TimeMark? = null,
    )

    fun put(launch: PlayerLaunch): Long {
        val launchId = nextLaunchId++
        launches[launchId] = LaunchEntry(launch)
        prune()
        return launchId
    }

    fun get(launchId: Long): PlayerLaunch? {
        prune()
        val entry = launches[launchId] ?: return null
        if (entry.exitedAt != null) {
            // The player came back (configuration change): reclaim the launch.
            launches[launchId] = entry.copy(exitedAt = null)
        }
        return entry.launch
    }

    fun update(launchId: Long, transform: (PlayerLaunch) -> PlayerLaunch) {
        val entry = launches[launchId] ?: return
        launches[launchId] = entry.copy(launch = transform(entry.launch))
    }

    fun remove(launchId: Long) {
        launches.remove(launchId)
    }

    fun clear() {
        nextLaunchId = 1L
        launches.clear()
    }

    /**
     * Called when the player screen goes away: the launch is dropped as soon as the restore
     * window expires, so leaving the player does not keep the payload alive for the session.
     */
    fun markExited(launchId: Long) {
        val entry = launches[launchId] ?: return
        launches[launchId] = entry.copy(exitedAt = exitClock.markNow())
    }

    /** Number of launches currently held by the store. */
    internal val size: Int get() = launches.size

    private fun prune() {
        val expired = launches.entries
            .filter { (_, entry) ->
                val exitedAt = entry.exitedAt
                exitedAt != null && exitedAt.elapsedNow() >= EXITED_LAUNCH_GRACE_MS.milliseconds
            }
            .map { it.key }
        expired.forEach { launches.remove(it) }

        while (launches.size > MAX_LAUNCHES) {
            // Prefer dropping launches whose player already exited, oldest first.
            val victim = launches.entries
                .filter { it.value.exitedAt != null }
                .minByOrNull { it.key }
                ?: launches.entries.minByOrNull { it.key }
                ?: break
            launches.remove(victim.key)
        }
    }
}

enum class PlayerResizeMode {
    Fit,
    Fill,
    Zoom,
    Stretch,
}

internal data class PlaybackKey(
    val sourceIdentity: String,
    val videoId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
)

data class PlayerNowPlayingInfo(
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
)

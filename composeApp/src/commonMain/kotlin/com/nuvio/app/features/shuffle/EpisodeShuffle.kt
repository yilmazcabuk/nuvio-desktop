package com.nuvio.app.features.shuffle

import com.nuvio.app.core.sync.LocalTransitionLock
import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlin.random.Random

internal fun EpisodeShuffle() =
    EpisodeShuffle(LocalTransitionLock(), Random.Default) { episodeReleaseContext(CurrentDateProvider.todayIsoDate()) }

package com.nuvio.app.features.streams

import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.usenet.UsenetPlayback
import com.nuvio.app.features.usenet.UsenetRepository

typealias StreamAutoPlayEvaluation = AutoPlayEvaluation<StreamItem>

object StreamAutoPlaySelector : StreamAutoPlayRules<StreamItem>(
    p2pEnabled = AppFeaturePolicy.p2pEnabled,
    canPlayUsenet = { UsenetRepository.isSupported && !UsenetPlayback.isMarkedUnavailable(it) },
)

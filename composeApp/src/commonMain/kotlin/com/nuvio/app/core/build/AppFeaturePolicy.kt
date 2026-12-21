package com.nuvio.app.core.build

internal expect val appDistribution: AppDistribution

object AppFeaturePolicy : DistributionFeatures(appDistribution)

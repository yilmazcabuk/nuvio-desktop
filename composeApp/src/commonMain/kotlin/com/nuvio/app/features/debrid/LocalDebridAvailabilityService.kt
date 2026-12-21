package com.nuvio.app.features.debrid

object LocalDebridAvailabilityService : CheckDebridAvailability(
    snapshot = DebridSettingsRepository::snapshot,
    checkCached = LocalDebridService::checkCached,
    checkOne = LocalDebridService::isCached,
)

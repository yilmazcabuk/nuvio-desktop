package com.nuvio.app.features.membership

import com.nuvio.app.features.profiles.NuvioProfile

fun resolveProfileBackground(
    profile: NuvioProfile,
    entitlements: CosmeticEntitlements,
    publicCatalog: Boolean = false,
): ProfileBackgroundSelection? = selectProfileBackground(
    catalogId = profile.profileBackgroundId,
    customUrl = profile.profileBackgroundUrl,
    entitlements = entitlements,
    publicCatalog = publicCatalog,
)

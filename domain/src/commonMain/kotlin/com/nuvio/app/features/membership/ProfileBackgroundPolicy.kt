package com.nuvio.app.features.membership

import com.nuvio.app.core.network.ServerConfiguration

sealed interface ProfileBackgroundSelection {
    data class Catalog(val id: String) : ProfileBackgroundSelection
    data class Custom(val url: String) : ProfileBackgroundSelection
}

val ServerConfiguration.hasPublicBackgroundCatalog: Boolean get() = isNuvioApi

fun CosmeticEntitlements.canUseProfileBackgrounds(publicCatalog: Boolean): Boolean =
    publicCatalog || includes(CosmeticEntitlement.PROFILE_BACKGROUNDS)

fun selectProfileBackground(
    catalogId: String?,
    customUrl: String?,
    entitlements: CosmeticEntitlements,
    publicCatalog: Boolean,
): ProfileBackgroundSelection? {
    if (!entitlements.canUseProfileBackgrounds(publicCatalog)) return null
    customUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return ProfileBackgroundSelection.Custom(it) }
    return catalogId?.trim()?.takeIf { it.isNotEmpty() }?.let { ProfileBackgroundSelection.Catalog(it) }
}

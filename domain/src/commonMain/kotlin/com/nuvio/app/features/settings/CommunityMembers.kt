package com.nuvio.app.features.settings

import kotlin.math.roundToInt

data class CommunityContributor(
    val login: String,
    val avatarUrl: String?,
    val profileUrl: String?,
    val totalContributions: Int,
)

data class CommunitySupporter(
    val key: String,
    val name: String,
    val avatarUrl: String?,
    val membershipLevel: String,
    val supporterSince: String?,
)

data class DonationProgress(
    val progressPercent: Int,
)

fun communityContributor(name: String?, avatar: String?, profile: String?, total: Int?): CommunityContributor? {
    val login = name?.trim().orEmpty()
    val contributions = total ?: 0
    if (login.isBlank() || contributions <= 0) return null
    return CommunityContributor(
        login = login,
        avatarUrl = avatar?.trim()?.takeIf { it.isNotBlank() },
        profileUrl = profile?.trim()?.takeIf { it.isNotBlank() },
        totalContributions = contributions,
    )
}

fun communitySupporter(
    displayName: String?,
    avatarUrl: String?,
    membershipLevel: String?,
    supporterSince: String?,
): CommunitySupporter? {
    val name = displayName?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return CommunitySupporter(
        key = "${name.lowercase()}-${supporterSince.orEmpty()}",
        name = name,
        avatarUrl = avatarUrl?.trim()?.takeIf { it.isNotBlank() },
        membershipLevel = membershipLevel?.trim()?.takeIf { it.isNotBlank() } ?: "SUPPORTER",
        supporterSince = supporterSince?.trim()?.takeIf { it.isNotBlank() },
    )
}

fun donationProgress(percent: Double): DonationProgress? = when {
    percent.isNaN() -> null
    percent >= 100.0 -> DonationProgress(100)
    percent <= 0.0 -> DonationProgress(0)
    else -> DonationProgress(percent.roundToInt().coerceAtMost(99))
}
